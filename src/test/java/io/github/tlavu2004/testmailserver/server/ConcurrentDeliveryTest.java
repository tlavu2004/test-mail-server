package io.github.tlavu2004.testmailserver.server;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.MailServer;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEventType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConcurrentDeliveryTest {

    private static final int CLIENTS = 16;
    private static final String RECIPIENT = "shared@example.com";

    @Test
    void concurrentSmtpDeliveriesKeepEveryMessage(@TempDir Path root) throws Exception {
        var deliveries = new ConcurrentLinkedQueue<MailboxEvent>();
        var server = new MailServer(root.toFile(), event -> {
            if (event instanceof MailboxEvent mailbox) {
                deliveries.add(mailbox);
            }
        });
        var ready = new CyclicBarrier(CLIENTS);
        Set<String> expected = new HashSet<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            server.startSMTP(0);
            var tasks = new ArrayList<Future<Void>>();
            for (int i = 0; i < CLIENTS; i++) {
                String message = "Subject: parallel " + i + "\r\n\r\nBody " + i + "\r\n";
                expected.add(message);
                tasks.add(executor.submit(() -> {
                    deliver(server.getSmtpPort(), message, ready);
                    return null;
                }));
            }
            for (var task : tasks) {
                task.get(30, TimeUnit.SECONDS);
            }

            var names = server.getMailboxes().getMessages(RECIPIENT);
            assertEquals(CLIENTS, names.size());
            assertEquals(CLIENTS, deliveries.size());
            Set<String> notified = new HashSet<>();
            Set<String> actual = new HashSet<>();
            for (var event : deliveries) {
                assertEquals(MailboxEventType.CREATED, event.type());
                assertEquals(RECIPIENT, event.mailbox());
                assertTrue(notified.add(event.message()), "Duplicate filename " + event.message());
                actual.add(Files.readString(root.resolve(RECIPIENT).resolve(event.message())));
            }
            assertEquals(names, notified);
            assertEquals(expected, actual);
        } finally {
            server.shutdown();
        }
    }

    private static void deliver(int port, String message, CyclicBarrier ready) throws Exception {
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 5000);
            socket.setSoTimeout(10000);
            var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            var writer = new PrintWriter(socket.getOutputStream(), false, StandardCharsets.US_ASCII);
            expect(reader, "220");
            for (String command : new String[]{"EHLO localhost", "MAIL FROM:<test@example.com>",
                    "RCPT TO:<" + RECIPIENT + ">"}) {
                writer.print(command + "\r\n");
                writer.flush();
                expect(reader, "250");
            }
            writer.print("DATA\r\n");
            writer.flush();
            expect(reader, "354");
            writer.print(message);
            writer.flush();
            ready.await(15, TimeUnit.SECONDS);
            writer.print(".\r\n");
            writer.flush();
            expect(reader, "250");
            writer.print("QUIT\r\n");
            writer.flush();
            expect(reader, "221");
        }
    }

    private static void expect(BufferedReader reader, String code) throws Exception {
        String reply = reader.readLine();
        assertTrue(reply != null && reply.startsWith(code + " "), "Expected " + code + ", received " + reply);
    }
}
