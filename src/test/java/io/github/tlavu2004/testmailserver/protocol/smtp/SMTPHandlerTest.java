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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void stillDeletesWhenCloseFails() throws IOException {
        Path file = directory.resolve("partial.msg");
        try (var stream = new FileOutputStream(file.toFile()) {
            @Override
            public void close() throws IOException {
                if (getChannel().isOpen()) {
                    super.close();
                    throw new IOException("Simulated close failure");
                }
            }
        }) {
            SMTPHandler.discardMessage(stream, file.toFile());
            assertFalse(Files.exists(file));
        }
    }

    @Test
    void failedDeletionDoesNotPreventClosingTheStream() throws IOException {
        Path file = directory.resolve("partial.msg");
        try (var stream = new FileOutputStream(file.toFile())) {
            // A nonempty directory cannot be deleted.
            SMTPHandler.discardMessage(stream, directory.toFile());
            assertFalse(stream.getChannel().isOpen());
            assertTrue(Files.exists(file));
        }
    }
}
