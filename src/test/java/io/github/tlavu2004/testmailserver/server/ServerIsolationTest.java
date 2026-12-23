package io.github.tlavu2004.testmailserver.server;

import java.io.File;
import java.net.Socket;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.MimeMessage;

import ch.qos.logback.classic.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.MailServer;
import io.github.tlavu2004.testmailserver.event.core.EventListeners;
import io.github.tlavu2004.testmailserver.event.core.ServerEvent;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionEvent;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionLogEvent;
import io.github.tlavu2004.testmailserver.event.session.SessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionLogEvent;
import io.github.tlavu2004.testmailserver.storage.Mailboxes;
import io.github.tlavu2004.testmailserver.support.ExpectedLogs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerIsolationTest {

    @Test
    void separateStoresKeepMailboxEventsSeparate(@TempDir File directory) throws Exception {
        var firstEvents = new ConcurrentLinkedQueue<ServerEvent>();
        var secondEvents = new ConcurrentLinkedQueue<ServerEvent>();
        var first = new MailServer(new File(directory, "first"), firstEvents::add);
        var second = new MailServer(new File(directory, "second"), secondEvents::add);
        try {
            var message = Files.writeString(directory.toPath().resolve("message"), "body").toFile();
            first.getMailboxes().addMessage("sender@example.com", List.of("first@example.com"), message);
            assertTrue(secondEvents.isEmpty());
            second.getMailboxes().addMessage("sender@example.com", List.of("recipient@example.com"), message);
            assertEquals(1, firstEvents.size());
            assertEquals(1, secondEvents.size());
            assertEquals("first@example.com", ((MailboxEvent) firstEvents.element()).mailbox());
            assertEquals("recipient@example.com", ((MailboxEvent) secondEvents.element()).mailbox());
        } finally {
            first.shutdown();
            second.shutdown();
        }
    }

    @Test
    void injectedStoreRetainsItsListenerAndBothProtocolsReportEvents(@TempDir File directory) throws Exception {
        var deliveries = new ConcurrentLinkedQueue<MailboxEvent>();
        var store = new Mailboxes(directory, deliveries::add);
        var events = new LinkedBlockingQueue<ServerEvent>();
        var server = new MailServer(store, events::add);
        try {
            assertSame(store, server.getMailboxes());
            var source = Files.writeString(directory.toPath().resolve("message"), "body");
            server.getMailboxes().addMessage("sender", List.of("recipient"), source.toFile());
            assertEquals(1, deliveries.size());
            assertTrue(events.isEmpty());

            server.startSMTP(0);
            server.startPOP3(0);
            try (var smtp = new Socket("127.0.0.1", server.getSmtpPort())) {
                smtp.setSoTimeout(3000);
                assertEquals('2', smtp.getInputStream().read());
                assertInstanceOf(SMTPSessionEvent.class, events.poll(3, TimeUnit.SECONDS));
                assertInstanceOf(SMTPSessionLogEvent.class, events.poll(3, TimeUnit.SECONDS));
                try (var pop3 = new Socket("127.0.0.1", server.getPop3Port())) {
                    pop3.setSoTimeout(3000);
                    assertEquals('+', pop3.getInputStream().read());
                    assertInstanceOf(POP3SessionEvent.class, events.poll(3, TimeUnit.SECONDS));
                    assertInstanceOf(POP3SessionLogEvent.class, events.poll(3, TimeUnit.SECONDS));
                }
            }
        } finally {
            server.shutdown();
        }
    }

    @Test
    void sharedStoreKeepsRedirectLocalToEachSmtpServer(@TempDir File directory) throws Exception {
        var store = new Mailboxes(directory);
        var first = new MailServer(store);
        var second = new MailServer(store);
        try {
            first.startSMTP(0);
            second.startSMTP(0);
            first.setRedirectToSender(true);
            send(first, "first");
            send(second, "second");
            assertEquals(1, store.getMessages("first@example.com").size());
            assertTrue(store.getMessages("second@example.com").isEmpty());
            assertEquals(1, store.getMessages("recipient@example.com").size());

            first.setRedirectToSender(false);
            second.setRedirectToSender(true);
            send(first, "first");
            send(second, "second");
            assertEquals(1, store.getMessages("first@example.com").size());
            assertEquals(1, store.getMessages("second@example.com").size());
            assertEquals(2, store.getMessages("recipient@example.com").size());
        } finally {
            first.shutdown();
            second.shutdown();
        }
    }

    @Test
    void listenerFailuresDoNotInterruptDeliveryOrRetrieval(@TempDir File directory) throws Exception {
        var attempted = new ConcurrentLinkedQueue<ServerEvent>();
        var failure = new IllegalStateException("Simulated listener failure");
        var disconnect = new IllegalStateException("Simulated disconnect listener failure");
        var closed = new CountDownLatch(2);
        try (var logs = new ExpectedLogs(EventListeners.class, event -> {
            var cause = ExpectedLogs.cause(event);
            if (cause == disconnect) {
                closed.countDown();
            }
            return cause == failure || cause == disconnect;
        })) {
            var server = new MailServer(directory, event -> {
                attempted.add(event);
                if (event instanceof SessionEvent session && session.type == SessionEvent.Type.CLOSED) {
                    throw disconnect;
                }
                throw failure;
            });
            exerciseDeliveryAndRetrieval(server);
            assertTrue(closed.await(5, TimeUnit.SECONDS), "Missing SMTP or POP3 disconnect warning");
            var warnings = logs.snapshot();
            assertEquals(attempted.size(), warnings.size());
            assertTrue(warnings.stream().allMatch(event -> event.getLevel() == Level.WARN));
            assertEquals(attempted.stream().map(event -> "Listener failed for " + event.getClass().getSimpleName())
                    .sorted().toList(),
                warnings.stream().map(event -> event.getFormattedMessage()).sorted().toList());
            assertTrue(attempted.stream().anyMatch(SMTPSessionLogEvent.class::isInstance));
            assertTrue(attempted.stream().anyMatch(MailboxEvent.class::isInstance));
            assertTrue(attempted.stream().anyMatch(POP3SessionLogEvent.class::isInstance));
        }
    }

    private static void exerciseDeliveryAndRetrieval(MailServer server) throws Exception {
        try {
            server.startSMTP(0);
            server.startPOP3(0);
            send(server, "alice");

            var props = new Properties();
            props.setProperty("mail.pop3.timeout", "5000");
            try (var store = Session.getInstance(props).getStore("pop3")) {
                store.connect("127.0.0.1", server.getPop3Port(), "recipient@example.com", "test");
                try (var inbox = store.getFolder("INBOX")) {
                    inbox.open(Folder.READ_ONLY);
                    assertEquals(1, inbox.getMessageCount());
                    assertEquals("From alice", inbox.getMessage(1).getContent().toString().strip());
                }
            }
        } finally {
            server.shutdown();
        }
    }

    private static void send(MailServer server, String sender) throws Exception {
        var props = new Properties();
        props.setProperty("mail.smtp.host", "127.0.0.1");
        props.setProperty("mail.smtp.port", Integer.toString(server.getSmtpPort()));
        props.setProperty("mail.smtp.timeout", "5000");
        var message = new MimeMessage(Session.getInstance(props));
        message.setFrom(sender + "@example.com");
        message.setRecipients(Message.RecipientType.TO, "recipient@example.com");
        message.setText("From " + sender);
        Transport.send(message);
    }
}
