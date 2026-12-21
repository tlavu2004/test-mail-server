package io.github.tlavu2004.testmailserver;

import java.io.File;
import java.net.Socket;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.event.ServerEvent;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionEvent;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionLogEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionLogEvent;
import io.github.tlavu2004.testmailserver.storage.Mailboxes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerIsolationTest {

    @Test
    void serversKeepRoutingAndEventsSeparate(@TempDir File directory) throws Exception {
        var firstEvents = new ConcurrentLinkedQueue<ServerEvent>();
        var secondEvents = new ConcurrentLinkedQueue<ServerEvent>();
        var first = new MailServer(new File(directory, "first"), firstEvents::add);
        var second = new MailServer(new File(directory, "second"), secondEvents::add);
        try {
            first.setRedirectToSender(true);
            var message = Files.writeString(directory.toPath().resolve("message"), "body").toFile();
            var recipients = List.of("recipient@example.com");
            first.getMailboxes().addMessage("sender@example.com", recipients, message);
            assertTrue(secondEvents.isEmpty());
            second.getMailboxes().addMessage("sender@example.com", recipients, message);
            assertEquals(1, firstEvents.size());
            assertEquals(1, secondEvents.size());
            assertEquals("sender@example.com", ((MailboxEvent) firstEvents.element()).mailbox());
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
}
