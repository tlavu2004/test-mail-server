package io.github.tlavu2004.testmailserver.integration;

import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.InetAddress;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

import org.jacoco.agent.rt.RT;
import org.jacoco.core.tools.ExecDumpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.integration.ProtocolTestSupport.Connection;

import static io.github.tlavu2004.testmailserver.integration.ProtocolTestSupport.checkDeliveries;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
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

    @Test
    void rejectsInvalidConsolePortWithoutStartingTheServer(@TempDir Path home) throws Exception {
        for (var port : List.of("-1", "65536", "not-a-port")) {
            var output = runCli(home, 2, "--console", "--smtp-port", port, "--language", "en");
            assertTrue(output.contains("--smtp-port") || output.contains("-s"), output);
        }
    }

    private static String runCli(Path home, int status, String... arguments) throws Exception {
        var args = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElseThrow(),
            "-Duser.home=" + home, "-Duser.language=zz",
            "-jar", System.getProperty("server.jar")));
        addCoverageAgent(args, 0);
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
        int coveragePort = 0;
        try (var first = new ServerSocket(0); var second = new ServerSocket(0)) {
            smtp = first.getLocalPort();
            pop = second.getLocalPort();
            if (collectCoverage()) {
                try (var coverage = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                    coveragePort = coverage.getLocalPort();
                }
            }
        }

        var java = ProcessHandle.current().info().command().orElseThrow();
        var args = new ArrayList<>(List.of(java, "-Duser.language=vi", "-jar", System.getProperty("server.jar"),
                "-c", "-s", Integer.toString(smtp), "-p", Integer.toString(pop), "-m", mailbox.toString()));
        addCoverageAgent(args, coveragePort);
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
            checkDeliveries(smtp, pop, mailbox);
            if (coveragePort != 0) {
                // Process.destroy() can terminate the JVM without running shutdown hooks on Windows.
                var dump = new ExecDumpClient().dump("127.0.0.1", coveragePort);
                dump.save(coverageData().toFile(), true);
            }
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

    private static boolean collectCoverage() {
        return System.getProperty("server.coverage.data") != null && !Boolean.getBoolean("server.coverage.skip");
    }

    private static Path coverageData() {
        return Path.of(System.getProperty("server.coverage.data"));
    }

    private static void addCoverageAgent(List<String> arguments, int port) throws URISyntaxException {
        if (collectCoverage()) {
            var agent = Path.of(RT.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            var output = port == 0
                ? "output=file,append=true,destfile=" + coverageData()
                : "output=tcpserver,address=127.0.0.1,port=" + port + ",dumponexit=false";
            arguments.add(1, "-javaagent:" + agent + "=includes=io.github.tlavu2004.testmailserver.*,"
                + output);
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

}
