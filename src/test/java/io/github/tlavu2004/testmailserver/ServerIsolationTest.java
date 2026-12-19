/**
 * Copyright 2018 (c) Eugene Khrustalev
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.tlavu2004.testmailserver;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerIsolationTest {

    @Test
    void serversKeepRoutingAndEventsSeparate(@TempDir File directory) throws Exception {
        var firstEvents = new ConcurrentLinkedQueue<Object>();
        var secondEvents = new ConcurrentLinkedQueue<Object>();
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
            assertEquals("sender@example.com", ((MailboxEvent) firstEvents.element()).mailbox);
            assertEquals("recipient@example.com", ((MailboxEvent) secondEvents.element()).mailbox);
        } finally {
            first.shutdown();
            second.shutdown();
        }
    }
}
