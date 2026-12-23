package io.github.tlavu2004.testmailserver.storage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import ch.qos.logback.classic.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.MailServer;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;
import io.github.tlavu2004.testmailserver.support.ExpectedLogs;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.*;

class AtomicDeliveryTest {
    private static final String USER = "reader@example.com";
    private static final String FIRST = "Subject: test\r\n\r\n";
    private static final String BODY = "complete body\r\n";

    @Test
    void pop3OnlySeesCompleteMessages(@TempDir Path root) throws Exception {
        var started = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var events = new ConcurrentLinkedQueue<MailboxEvent>();
        var storage = new Mailboxes(root.toFile(), events::add) {
            @Override
            void copyContents(Path source, Path pending) throws IOException {
                try (var output = Files.newOutputStream(pending)) {
                    output.write(FIRST.getBytes(US_ASCII));
                    output.flush();
                    started.countDown();
                    try {
                        assertTrue(resume.await(15, TimeUnit.SECONDS));
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IOException(ex);
                    }
                    output.write(BODY.getBytes(US_ASCII));
                }
            }
        };
        var server = new MailServer(storage);
        var source = Files.writeString(root.resolve("source"), FIRST + BODY);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            server.startPOP3(0);
            var delivery = executor.submit(() -> storage.addMessage("sender", List.of(USER), source.toFile()));
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                try (var files = Files.list(root.resolve(USER))) {
                    assertEquals(FIRST.length(), Files.size(files.findFirst().orElseThrow()));
                }
                checkMailbox(server.getPop3Port(), false);
                assertTrue(storage.getMailboxes().isEmpty());
                assertTrue(events.isEmpty());
            } finally {
                resume.countDown();
            }
            delivery.get(5, TimeUnit.SECONDS);
            checkMailbox(server.getPop3Port(), true);
            assertEquals(1, events.size());
            try (var files = Files.list(root.resolve(USER))) {
                assertEquals(1, files.count());
            }
        } finally {
            server.shutdown();
        }
    }

    private static void checkMailbox(int port, boolean published) throws IOException {
        try (var socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(3000);
            var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), US_ASCII));
            var out = new PrintWriter(socket.getOutputStream(), true, US_ASCII);
            assertTrue(in.readLine().startsWith("+OK"));
            out.println("USER " + USER);
            assertEquals("+OK", in.readLine());
            out.println("PASS test");
            assertEquals("+OK", in.readLine());
            out.println("STAT");
            int size = FIRST.length() + BODY.length();
            assertEquals(published ? "+OK 1 " + size : "+OK 0 0", in.readLine());
            out.println("LIST");
            assertEquals("+OK", in.readLine());
            if (published) {
                assertEquals("1 " + size, in.readLine());
            }
            assertEquals(".", in.readLine());
            out.println("RETR 1");
            if (published) {
                assertEquals("+OK " + size, in.readLine());
                assertEquals("Subject: test", in.readLine());
                assertEquals("", in.readLine());
                assertEquals("complete body", in.readLine());
                assertEquals(".", in.readLine());
            } else {
                assertTrue(in.readLine().startsWith("-ERR"));
            }
        }
    }

    @Test
    void failedCopyLeavesNoFilesOrEvents(@TempDir Path root) throws IOException {
        var events = new ConcurrentLinkedQueue<MailboxEvent>();
        var storage = new Mailboxes(root.toFile(), events::add) {
            @Override
            void copyContents(Path source, Path pending) throws IOException {
                Files.writeString(pending, FIRST);
                throw new IOException("interrupted copy");
            }
        };
        var source = root.resolve("source").toFile();
        try (var logs = new ExpectedLogs(Mailboxes.class, event ->
                event.getFormattedMessage().startsWith("Could not copy file '" + source + "' to '")
                    && event.getFormattedMessage().endsWith(": interrupted copy"))) {
            var failure = assertThrows(RuntimeException.class,
                () -> storage.addMessage("sender", List.of(USER), source));
            assertEquals("interrupted copy", failure.getCause().getMessage());
            assertEquals(1, logs.list.size());
            assertEquals(Level.ERROR, logs.list.getFirst().getLevel());
        }
        assertTrue(events.isEmpty());
        try (var files = Files.list(root.resolve(USER))) {
            assertEquals(0, files.count());
        }
    }
}
