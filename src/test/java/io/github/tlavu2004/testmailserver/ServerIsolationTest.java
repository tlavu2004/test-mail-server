package io.github.tlavu2004.testmailserver;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.event.ServerEvent;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
