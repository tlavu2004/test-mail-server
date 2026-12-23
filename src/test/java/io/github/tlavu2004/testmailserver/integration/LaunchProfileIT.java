package io.github.tlavu2004.testmailserver.integration;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.MailServer;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class LaunchProfileIT {
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private static final String SERVER_CLASS = MailServer.class.getName();

    @Test
    @Timeout(300)
    void launchesBothProtocolsAndRestartsOnTheSamePorts(@TempDir Path temp) throws Exception {
        String mode = System.getProperty("launch.mode", "");
        assertTrue(List.of("gui", "console").contains(mode), "Set -Dlaunch.mode=gui or console");

        int smtp;
        int pop;
        try (var first = new ServerSocket(0); var second = new ServerSocket(0)) {
            smtp = first.getLocalPort();
            pop = second.getLocalPort();
        }
        for (String language : List.of("en", "vi", "ru")) {
            exercise(mode, language, smtp, pop, temp);
        }
    }

    private static void exercise(String mode, String language, int smtp, int pop, Path temp) throws Exception {
        Path mailbox = temp.resolve(language).toAbsolutePath();
        var log = new ByteArrayOutputStream();
        var args = new ArrayList<>(WINDOWS
            ? List.of("cmd.exe", "/d", "/c", "mvnw.cmd")
            : List.of("./mvnw"));
        args.addAll(List.of("-B", "-P" + mode, "-Dserver.language=" + language,
            "-Dsmtp.port=" + smtp, "-Dpop3.port=" + pop, "-Dmail.dir=" + mailbox));
        var builder = new ProcessBuilder(args).redirectErrorStream(true);
        builder.environment().put("JAVA_HOME", System.getProperty("java.home"));
        Process wrapper = builder.start();
        // Capture the output through a pipe so Windows descendants cannot hold a temp log file open.
        Thread outputReader = Thread.ofVirtual().start(() -> {
            try (var output = wrapper.getInputStream()) {
                output.transferTo(log);
            } catch (IOException failure) {
                log.writeBytes(("Output capture failed: " + failure + "\n").getBytes(UTF_8));
            }
        });

        List<ProcessHandle> descendants = new ArrayList<>();
        try {
            awaitStartup(wrapper, log, mode, language, smtp, pop);
            ProcessHandle server = awaitServer(wrapper, mailbox);
            descendants.addAll(wrapper.descendants().toList());
            assertTrue(descendants.contains(server), "Server must belong to this launch");
            ProcessHandle maven = server.parent().orElseThrow();
            assertTrue(maven.equals(wrapper.toHandle()) || descendants.contains(maven),
                "Server parent must belong to this launch");

            ProtocolTestSupport.checkDeliveries(smtp, pop, mailbox);
            stopMaven(maven);
            server.onExit().get(30, TimeUnit.SECONDS);
            assertFalse(server.isAlive(), "Application JVM survived its Maven parent");
            assertTrue(wrapper.waitFor(30, TimeUnit.SECONDS), "Maven wrapper did not exit");
            await(() -> !listening(smtp) && !listening(pop), Duration.ofSeconds(15), "Both ports released");
            System.out.printf("%s/%s: all four encodings passed; ports released%n", mode, language);
        } catch (Exception | AssertionError failure) {
            failure.addSuppressed(new AssertionError(log.toString(UTF_8)));
            throw failure;
        } finally {
            // Collect only descendants of the test launch, including after a partial startup.
            descendants.addAll(wrapper.descendants().toList());
            for (ProcessHandle child : descendants.reversed()) {
                if (child.isAlive()) {
                    child.destroyForcibly();
                    child.onExit().get(10, TimeUnit.SECONDS);
                }
            }
            if (wrapper.isAlive()) {
                wrapper.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
            outputReader.join(Duration.ofSeconds(10));
            if (outputReader.isAlive()) {
                wrapper.getInputStream().close();
                outputReader.join(Duration.ofSeconds(5));
            }
        }
    }

    private static void awaitStartup(Process wrapper, ByteArrayOutputStream log, String mode, String language, int smtp, int pop)
            throws InterruptedException {
        String title = ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag(language),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT))
            .getString("app.title");
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        while (System.nanoTime() < deadline) {
            assertTrue(wrapper.isAlive(), "Maven exited during startup");
            String output = log.toString(UTF_8);
            if (output.contains("SMTP server started on port " + smtp)
                    && output.contains("POP3 server started on port " + pop)
                    && (mode.equals("console") || output.contains("Desktop window opened: " + title))) {
                if (mode.equals("console")) {
                    assertFalse(output.contains("Desktop window opened:"), "Console opened a GUI");
                }
                return;
            }
            Thread.sleep(100);
        }
        fail("Server did not start within 120 seconds");
    }

    private static ProcessHandle awaitServer(Process wrapper, Path mailbox) throws Exception {
        Path jcmd = Path.of(System.getProperty("java.home"), "bin", WINDOWS ? "jcmd.exe" : "jcmd");
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            assertTrue(wrapper.isAlive(), "Maven exited during startup");
            Process command = new ProcessBuilder(jcmd.toString(), "-l").redirectErrorStream(true).start();
            try {
                assertTrue(command.waitFor(10, TimeUnit.SECONDS), "jcmd timed out");
                String listing = new String(command.getInputStream().readAllBytes(), UTF_8);
                for (String line : listing.lines().toList()) {
                    if (line.contains(SERVER_CLASS) && line.contains(mailbox.toString())) {
                        long pid = Long.parseLong(line.split(" ", 2)[0]);
                        var handle = ProcessHandle.of(pid);
                        if (handle.isPresent() && wrapper.descendants().anyMatch(handle.get()::equals)) {
                            return handle.get();
                        }
                    }
                }
            } finally {
                if (command.isAlive()) {
                    command.destroyForcibly().waitFor();
                }
            }
            Thread.sleep(100);
        }
        return fail("Server JVM not found among Maven wrapper descendants");
    }

    private static void stopMaven(ProcessHandle maven) throws Exception {
        if (WINDOWS) {
            // Windows has no POSIX SIGINT. Terminate Maven alone to test parent-exit handling.
            assertTrue(maven.destroy(), "Could not terminate Maven");
        } else {
            Process interrupt = new ProcessBuilder("kill", "-INT", Long.toString(maven.pid())).start();
            assertTrue(interrupt.waitFor(10, TimeUnit.SECONDS) && interrupt.exitValue() == 0,
                "Could not interrupt Maven");
        }
        maven.onExit().get(30, TimeUnit.SECONDS);
    }

    private static boolean listening(int port) {
        try (var client = new Socket()) {
            client.connect(new InetSocketAddress("127.0.0.1", port), 500);
            return true;
        } catch (ConnectException refused) {
            return false;
        } catch (IOException failure) {
            throw new AssertionError("Could not check port " + port, failure);
        }
    }

    private static void await(BooleanSupplier condition, Duration timeout, String description)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(100);
        }
        fail("Timed out waiting for " + description);
    }
}
