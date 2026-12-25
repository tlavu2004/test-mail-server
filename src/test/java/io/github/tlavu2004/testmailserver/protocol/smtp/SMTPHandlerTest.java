/*
 * Copyright 2024 (c) Truong Le Anh Vu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.github.tlavu2004.testmailserver.protocol.smtp;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import ch.qos.logback.classic.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.support.ExpectedLogs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SMTPHandlerTest {

    @TempDir
    Path directory;

    @Test
    void closesPartialMessageBeforeDeletingIt() throws IOException {
        Path file = directory.resolve("partial.msg");
        try (var stream = new FileOutputStream(file.toFile()) {
            @Override
            public void close() throws IOException {
                if (getChannel().isOpen()) {
                    assertTrue(Files.exists(file));
                }
                super.close();
            }
        }) {
            stream.write(42);
            SMTPHandler.discardMessage(stream, file.toFile());
            assertFalse(stream.getChannel().isOpen());
            assertFalse(Files.exists(file));
        }
    }

    @Test
    void discardsTemporaryMessageWithoutAnOpenStream() throws IOException {
        Path file = Files.createFile(directory.resolve("partial.msg"));
        SMTPHandler.discardMessage(null, file.toFile());
        assertFalse(Files.exists(file));
    }

    @Test
    void stillDeletesWhenCloseFails() throws IOException {
        Path file = directory.resolve("partial.msg");
        var failure = new IOException("Simulated close failure");
        try (var logs = new ExpectedLogs(SMTPHandler.class, event -> ExpectedLogs.cause(event) == failure);
             var stream = new FileOutputStream(file.toFile()) {
            @Override
            public void close() throws IOException {
                if (getChannel().isOpen()) {
                    super.close();
                    throw failure;
                }
            }
        }) {
            SMTPHandler.discardMessage(stream, file.toFile());
            assertFalse(Files.exists(file));
            assertEquals(1, logs.list.size());
            assertEquals(Level.ERROR, logs.list.getFirst().getLevel());
            assertEquals("Could not close temporary message '" + file + "'", logs.list.getFirst().getFormattedMessage());
        }
    }

    @Test
    void failedDeletionDoesNotPreventClosingTheStream() throws IOException {
        Path file = directory.resolve("partial.msg");
        String expected = "Could not delete temporary message '" + directory + "'";
        try (var logs = new ExpectedLogs(SMTPHandler.class, event -> expected.equals(event.getFormattedMessage()));
             var stream = new FileOutputStream(file.toFile())) {
            // A nonempty directory cannot be deleted.
            SMTPHandler.discardMessage(stream, directory.toFile());
            assertFalse(stream.getChannel().isOpen());
            assertTrue(Files.exists(file));
            assertEquals(1, logs.list.size());
            assertEquals(Level.ERROR, logs.list.getFirst().getLevel());
            assertInstanceOf(IOException.class, ExpectedLogs.cause(logs.list.getFirst()));
        }
    }
}
