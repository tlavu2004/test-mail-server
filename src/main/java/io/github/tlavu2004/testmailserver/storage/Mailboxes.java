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

package io.github.tlavu2004.testmailserver.storage;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.tlavu2004.testmailserver.event.core.EventListeners;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEventType;

/**
 * Mailboxes manager.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public class Mailboxes {

    private static final Logger logger = LoggerFactory.getLogger(Mailboxes.class);
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private final Consumer<? super MailboxEvent> events;
    private final File root;

    /**
     * Creates a mailbox manager.
     *
     * @param root path to root directory to store user mailboxes
     */
    public Mailboxes(File root) {
        this(root, event -> { });
    }

    public Mailboxes(File root, Consumer<? super MailboxEvent> events) {
        this.events = EventListeners.isolate(events);
        this.root = root;
    }

    public File getRoot() {
        return root;
    }

    /**
     * Finds all mailboxes containing messages.
     *
     * @return the set of mailboxes
     */
    public Set<String> getMailboxes() {
        try (var paths = Files.walk(getRoot().toPath(), 1)) {
            return paths
                .map(Path::toFile)
                .filter(File::isDirectory)
                .filter(file -> getRoot().equals(file.getParentFile()))
                .filter(file -> {
                    final File[] files = file.listFiles((_, name) -> name != null && name.endsWith(".msg"));
                    return files != null && files.length > 0;
                })
                .map(File::getName)
                .collect(Collectors.toSet());
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    /**
     * Lookup for all messages in the given mailbox.
     *
     * @param mailbox mailbox to lookup
     * @return the set of mail messages
     */
    public Set<String> getMessages(String mailbox) {
        final Set<String> mails = new TreeSet<>();
        final File dir = new File(getRoot(), mailbox);
        if (dir.exists() && dir.isDirectory()) {
            final Iterator<File> iterator = FileUtils.iterateFiles(dir, new String[]{"msg"}, false);
            while (iterator.hasNext()) {
                mails.add(iterator.next().getName());
            }
        }
        return mails;
    }

    /**
     * Adds a message to the users' mailboxes.
     *
     * @param from    message sender
     * @param to      message recipients
     * @param message the message
     * @return the set of files in users' mailboxes
     */
    public Set<String> addMessage(String from, List<String> to, File message) {
        return addMessage(from, to, message, false);
    }

    /**
     * Delivers one message using the routing decision supplied by the caller.
     *
     * @param from message sender
     * @param to message recipients
     * @param message message file
     * @param redirectToSender deliver only to the sender for this message
     * @return paths of the delivered copies
     */
    public Set<String> addMessage(String from, List<String> to, File message, boolean redirectToSender) {
        final String fileName = TIMESTAMP.format(LocalDateTime.now()) + "-" + UUID.randomUUID() + ".msg";

        final Set<String> destinations;
        if (redirectToSender) {
            destinations = Collections.singleton(stripRecipient(from));
        } else {
            destinations = to.stream().map(this::stripRecipient).collect(Collectors.toSet());
        }
        final Set<File> destinationFiles = destinations.stream()
            .map(dest -> new File(new File(getRoot(), dest), fileName))
            .collect(Collectors.toSet());

        destinationFiles.forEach(dest -> copyFile(message, dest));

        destinations.stream()
            .map(dest -> new MailboxEvent(dest, fileName, MailboxEventType.CREATED))
            .forEach(events);

        return destinationFiles.stream().map(File::getAbsolutePath).collect(Collectors.toSet());
    }

    /**
     * Gets a message from the mailbox.
     *
     * @param mailbox mailbox
     * @param message message filename
     * @return the message
     */
    public File getMessage(String mailbox, String message) {
        return new File(new File(getRoot(), mailbox), message);
    }

    /**
     * Removes "<" and ">" from recipient name.
     *
     * @param recipient recipient to strip
     * @return stripped recipient
     */
    private String stripRecipient(String recipient) {
        recipient = recipient.trim();
        while (recipient.startsWith("<")) {
            recipient = recipient.substring(1);
        }
        while (recipient.endsWith(">")) {
            recipient = recipient.substring(0, recipient.length() - 1);
        }
        return recipient;
    }

    private void copyFile(File source, File dest) {
        try {
            Path directory = Files.createDirectories(dest.getParentFile().toPath());
            Path target = dest.toPath();
            // Readers only enumerate .msg files. Keep the rename on the same filesystem.
            Path pending = Files.createTempFile(directory, ".delivery-", ".tmp");
            try {
                copyContents(source.toPath(), pending);
                // ATOMIC_MOVE alone may replace an existing target on some platforms.
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    throw new FileAlreadyExistsException(target.toString());
                }
                Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException | RuntimeException failure) {
                try {
                    Files.deleteIfExists(pending);
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        } catch (IOException ex) {
            logger.error("Could not copy file '{}' to '{}': {}", source, dest, ex.getMessage());
            throw new RuntimeException(ex);
        }
    }

    void copyContents(Path source, Path pending) throws IOException {
        try (var output = Files.newOutputStream(pending)) {
            Files.copy(source, output);
        }
    }
}
