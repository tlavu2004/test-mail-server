package io.github.tlavu2004.testmailserver.integration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.MailServer;
import io.github.tlavu2004.testmailserver.event.session.SessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionLogEvent;
import io.github.tlavu2004.testmailserver.integration.ProtocolTestSupport.Connection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolRecoveryTest {
    private static final String RECIPIENT = "receiver@example.com";
    private static final String MESSAGE = "Subject: Recovery\r\n\r\nComplete body\r\n";
    private static final String PARTIAL = "Incomplete message";

    @Test
    void pop3KeepsUidlAcrossSessionsAndAppliesDeletionOnlyOnQuit(@TempDir Path mailbox) throws Exception {
        var server = new MailServer(mailbox.toFile(), event -> { });
        try {
            server.startSMTP(0);
            server.startPOP3(0);
            deliver(server.getSmtpPort());
            int pop = server.getPop3Port();

            String uidl;
            try (var client = new Connection(pop)) {
                selectMailbox(client);
                client.command("UIDL", "+OK");
                uidl = client.readMessage();
                assertTrue(uidl.matches("1 \\S+\r\n"), uidl);
                client.command("DELE 1", "+OK");
                client.command("DELE 1", "-ERR");
                client.command("RETR 1", "-ERR");
                client.command("RSET", "+OK");
                assertMessageCanBeRetrieved(client);
                client.command("QUIT", "+OK");
            }
            try (var client = new Connection(pop)) {
                selectMailbox(client);
                client.command("UIDL", "+OK");
                assertEquals(uidl, client.readMessage());
                client.command("DELE 1", "+OK");
                // A dropped session must not commit the pending deletion.
            }
            try (var client = new Connection(pop)) {
                selectMailbox(client);
                client.command("UIDL", "+OK");
                assertEquals(uidl, client.readMessage());
                client.command("DELE 1", "+OK");
                client.command("QUIT", "+OK");
            }
            assertEmptyMailbox(pop);
        } finally {
            server.shutdown();
        }
    }

    @Test
    void smtpRejectsEarlyDataAndRecoversAfterAnInterruptedTransfer(@TempDir Path mailbox) throws Exception {
        var dataReceived = new CountDownLatch(1);
        var disconnected = new CountDownLatch(1);
        var server = new MailServer(mailbox.toFile(), event -> {
            if (event instanceof SMTPSessionLogEvent log && PARTIAL.equals(log.log)) {
                dataReceived.countDown();
            }
            if (event instanceof SMTPSessionEvent session && session.type == SessionEvent.Type.CLOSED) {
                disconnected.countDown();
            }
        });
        try {
            server.startSMTP(0);
            server.startPOP3(0);
            int smtp = server.getSmtpPort();
            int pop = server.getPop3Port();

            try (var client = new Connection(smtp)) {
                client.expect("220");
                client.command("EHLO localhost", "250");
                client.command("DATA", "550");
                client.command("MAIL FROM:<sender@example.com>", "250");
                client.command("DATA", "554");
                client.command("RCPT TO:<" + RECIPIENT + ">", "250");
                client.command("DATA", "354");
                client.send(PARTIAL);
                assertTrue(dataReceived.await(5, TimeUnit.SECONDS), "Server did not receive partial DATA");
            }
            assertTrue(disconnected.await(5, TimeUnit.SECONDS), "SMTP disconnect cleanup did not finish");
            assertEmptyMailbox(pop);

            deliver(smtp);
            try (var client = new Connection(pop)) {
                selectMailbox(client);
                client.commandExact("STAT", "+OK 1 " + MESSAGE.length());
                assertMessageCanBeRetrieved(client);
                client.command("QUIT", "+OK");
            }
        } finally {
            server.shutdown();
        }
    }

    private static void deliver(int port) throws IOException {
        try (var client = new Connection(port)) {
            client.expect("220");
            client.command("EHLO localhost", "250");
            client.command("MAIL FROM:<sender@example.com>", "250");
            client.command("RCPT TO:<" + RECIPIENT + ">", "250");
            client.command("DATA", "354");
            client.command(MESSAGE + ".", "250");
            client.command("QUIT", "221");
        }
    }

    private static void assertEmptyMailbox(int port) throws IOException {
        try (var client = new Connection(port)) {
            selectMailbox(client);
            client.commandExact("STAT", "+OK 0 0");
            client.command("UIDL", "+OK");
            assertEquals("", client.readMessage());
            client.command("QUIT", "+OK");
        }
    }

    private static void selectMailbox(Connection client) throws IOException {
        client.expect("+OK");
        client.command("USER " + RECIPIENT, "+OK");
        client.command("PASS test", "+OK");
    }

    private static void assertMessageCanBeRetrieved(Connection client) throws IOException {
        client.commandExact("RETR 1", "+OK " + MESSAGE.length());
        assertEquals(MESSAGE, client.readMessage());
    }
}
