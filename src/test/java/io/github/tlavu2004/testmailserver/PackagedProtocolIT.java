package io.github.tlavu2004.testmailserver;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class PackagedProtocolIT {
    private static final String USER = "MixedCase@example.com";

    @Test
    void executableJarEnablesWindowsUnicodeConsoleOutput() throws IOException {
        try (var jar = new JarFile(System.getProperty("server.jar"))) {
            assertEquals("ALL-UNNAMED", jar.getManifest().getMainAttributes().getValue("Enable-Native-Access"));
        }
    }

    @Test
    @Timeout(45)
    void localizedHelpAndErrorsRespectSavedChoiceAndOverrides(@TempDir Path home) throws Exception {
        assertTrue(runCli(home, 0, "-h").contains("Usage:"));
        var file = home.resolve(".config/test-mail-server/language");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "vi");
        assertTrue(runCli(home, 0, "--help").contains("Cách dùng:"));
        assertTrue(runCli(home, 0, "--help", "--language", "ru").contains("Использование:"));
        assertTrue(runCli(home, 0, "-l", "en", "-h").contains("Show this help"));
        assertTrue(runCli(home, 2, "--unknown", "-l", "vi").contains("Tùy chọn không xác định"));
        assertTrue(runCli(home, 2, "-l", "ru", "-p").contains("Не указано значение"));
        assertTrue(runCli(home, 2, "-c", "-s", "70000").contains("Cổng của -s"));
        assertTrue(runCli(home, 2, "-l", "zz").contains("Ngôn ngữ không được hỗ trợ"));
        assertEquals("vi", Files.readString(file));
    }

    @Test
    @Timeout(45)
    void setLanguagePersistsAcrossLaunchesAndRejectsInvalidChanges(@TempDir Path home) throws Exception {
        var file = home.resolve(".config/test-mail-server/language");
        assertTrue(runCli(home, 0, "--set-language", "RU").contains("Сохранён язык по умолчанию: ru"));
        assertTrue(runCli(home, 0, "--help").contains("Использование:"));
        assertTrue(runCli(home, 0, "--help", "-l", "vi").contains("Cách dùng:"));
        assertTrue(runCli(home, 0, "--help").contains("Использование:"));
        assertTrue(runCli(home, 2, "--set-language").contains("Не указано значение для --set-language"));
        runCli(home, 2, "--set-language", "zz");
        runCli(home, 2, "--set-language", "en", "-c");
        assertEquals("ru", Files.readString(file));
        assertTrue(runCli(home, 0, "--set-language=vi").contains("Đã lưu ngôn ngữ mặc định: vi"));
        assertEquals("vi", Files.readString(file));
    }

    @Test
    void helpCannotBypassStandaloneLanguageValidation(@TempDir Path home) throws Exception {
        var file = home.resolve(".config/test-mail-server/language");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "vi");
        String error = "Hãy dùng riêng tùy chọn --set-language.";
        assertTrue(runCli(home, 2, "--set-language", "ru", "--help").contains(error));
        assertEquals("vi", Files.readString(file));
        assertTrue(runCli(home, 2, "--help", "--set-language", "ru").contains(error));
        assertEquals("vi", Files.readString(file));
    }

    private static String runCli(Path home, int status, String... arguments) throws Exception {
        var args = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElseThrow(),
            "-Duser.home=" + home, "-Duser.language=zz",
            "-jar", System.getProperty("server.jar")));
        args.addAll(List.of(arguments));
        var output = home.resolve("cli.log");
        var process = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertTrue(process.waitFor(10, TimeUnit.SECONDS));
            var text = Files.readString(output, UTF_8);
            assertEquals(status, process.exitValue(), text);
            return text;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly().waitFor();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-l vi", "--language ru", "--language en"})
    @Timeout(45)
    void acceptsMixedCaseCommandsAndPreservesMessageCase(String language, @TempDir Path temp) throws Exception {
        Path mailbox = Files.createDirectory(temp.resolve("mailbox"));
        int smtp;
        int pop;
        try (var first = new ServerSocket(0); var second = new ServerSocket(0)) {
            smtp = first.getLocalPort();
            pop = second.getLocalPort();
        }

        var java = ProcessHandle.current().info().command().orElseThrow();
        var args = new ArrayList<>(List.of(java, "-Duser.language=vi", "-jar", System.getProperty("server.jar"),
                "-c", "-s", Integer.toString(smtp), "-p", Integer.toString(pop), "-m", mailbox.toString()));
        if (!language.isEmpty()) {
            args.addAll(List.of(language.split(" ")));
        }
        var server = new ProcessBuilder(args)
                .redirectErrorStream(true).redirectOutput(temp.resolve("server.log").toFile()).start();
        try {
            awaitStartup(server, pop);
            try (var client = new Connection(smtp)) {
                client.expect("220");
                client.command("nOoP", "250");
                client.command("EHLO localhost", "250");
                client.command("MAIL FROM:<Sender@example.com>", "250");
                client.command("RCPT TO:<" + USER + ">", "250");
                client.command("DATA", "354");
                client.command("Subject: MiXeD\r\n\r\nqUiT\r\n.", "250");
                client.command("QUIT", "221");
            }
            // Compare actual directory names even on case-insensitive filesystems.
            try (var entries = Files.list(mailbox)) {
                assertTrue(entries.anyMatch(path -> USER.equals(path.getFileName().toString())));
            }
            try (var inbox = new Connection(pop)) {
                inbox.expect("+OK");
                inbox.command("uSeR " + USER, "+OK");
                inbox.command("pass Test", "+OK");
                inbox.command("STAT", "+OK 1 ");
                inbox.command("RETR 1", "+OK");
                assertEquals("Subject: MiXeD", inbox.reader.readLine());
                assertEquals("", inbox.reader.readLine());
                assertEquals("qUiT", inbox.reader.readLine());
                assertEquals(".", inbox.reader.readLine());
                inbox.command("QUIT", "+OK");
            }
            checkDelivery(smtp, pop, mailbox, "7bit", "Plain ASCII");
            checkDelivery(smtp, pop, mailbox, "8bit", "Hello, tiếng Việt, Привет 👋");
            checkDelivery(smtp, pop, mailbox, "base64", "SGVsbG8=");
            checkDelivery(smtp, pop, mailbox, "quoted-printable", "Ti=E1=BA=BFng Vi=E1=BB=87t");
            var log = new String(Files.readAllBytes(temp.resolve("server.log")), US_ASCII);
            assertTrue(log.contains("SMTP server started on port " + smtp), log);
            assertTrue(log.contains("POP3 server started on port " + pop), log);
        } catch (Exception | AssertionError failure) {
            failure.addSuppressed(new AssertionError(new String(Files.readAllBytes(temp.resolve("server.log")), US_ASCII)));
            throw failure;
        } finally {
            server.destroy();
            if (!server.waitFor(5, TimeUnit.SECONDS)) {
                server.destroyForcibly().waitFor();
            }
        }
    }

    private static void checkDelivery(int smtp, int pop, Path mailbox, String encoding, String body)
            throws IOException {
        String recipient = encoding + "@example.com";
        String headers = "Subject: Round trip\r\nContent-Type: text/plain; charset=UTF-8\r\n"
                + "Content-Transfer-Encoding: " + encoding + "\r\n\r\n";
        String data = headers + body + "\r\n";
        if (encoding.equals("8bit")) {
            data += ".\r\n.more\r\n..last\r\n";
        }
        try (var client = new Connection(smtp)) {
            client.expect("220");
            client.command("EHLO localhost", "250");
            client.command("MAIL FROM:<sender@example.com>", "250");
            client.command("RCPT TO:<" + recipient + ">", "250");
            client.command("DATA", "354");
            client.command(data.replace("\r\n.", "\r\n..") + ".", "250");
            client.command("QUIT", "221");
        }
        byte[] expected = data.getBytes(UTF_8);
        try (var files = Files.list(mailbox.resolve(recipient))) {
            Path message = files.filter(file -> file.toString().endsWith(".msg")).findFirst().orElseThrow();
            assertArrayEquals(expected, Files.readAllBytes(message));
        }
        try (var inbox = new Connection(pop)) {
            inbox.expect("+OK");
            inbox.command("USER " + recipient, "+OK");
            inbox.command("PASS test", "+OK");
            inbox.command("STAT", "+OK 1 " + expected.length);
            inbox.command("TOP 1 0", "+OK");
            assertEquals(headers, inbox.readMessage());
            inbox.command("TOP 1 1", "+OK");
            assertEquals(headers + body + "\r\n", inbox.readMessage());
            inbox.command("RETR 1", "+OK " + expected.length);
            assertEquals(data, inbox.readMessage());
            inbox.command("QUIT", "+OK");
        }
    }

    private static void awaitStartup(Process server, int port) throws Exception {
        long start = System.nanoTime();
        while (System.nanoTime() - start < TimeUnit.SECONDS.toNanos(15)) {
            assertTrue(server.isAlive(), "Console server exited during startup");
            try (var probe = new Connection(port)) {
                probe.expect("+OK");
                probe.command("QUIT", "+OK");
                return;
            } catch (ConnectException starting) {
                Thread.sleep(100);
            }
        }
        fail("POP3 did not start within 15 seconds");
    }

    private static final class Connection implements AutoCloseable {
        private final Socket socket = new Socket();
        private final BufferedReader reader;

        Connection(int port) throws IOException {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 2000);
            socket.setSoTimeout(5000);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8));
        }

        void command(String text, String expected) throws IOException {
            socket.getOutputStream().write((text + "\r\n").getBytes(UTF_8));
            expect(expected);
        }

        String readMessage() throws IOException {
            var result = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.equals(".")) {
                    return result.toString();
                }
                result.append(line.startsWith("..") ? line.substring(1) : line).append("\r\n");
            }
            throw new IOException("POP3 disconnected before the message terminator");
        }

        void expect(String prefix) throws IOException {
            String reply = reader.readLine();
            assertTrue(reply != null && reply.startsWith(prefix), "Expected " + prefix + ", got " + reply);
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
