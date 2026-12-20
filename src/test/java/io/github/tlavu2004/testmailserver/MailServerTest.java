/*
 * Copyright 2024 (c) Truong Le Anh Vu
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
import java.util.Properties;
import jakarta.mail.Authenticator;
import jakarta.mail.BodyPart;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.tlavu2004.testmailserver.storage.Mailboxes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public class MailServerTest {

    private static final String LOREM_IPSUM = "Lorem ipsum dolor sit amet, consectetur adipiscing elit,\n"
        + "sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.\n"
        + "Ut enim ad minim veniam, quis nostrud exercitation ullamco laboris\n"
        + "nisi ut aliquip ex ea commodo consequat. Duis aute irure dolor in\n"
        + "reprehenderit in voluptate velit esse cillum dolore eu fugiat nulla\n"
        + "pariatur. Excepteur sint occaecat cupidatat non proident, sunt in\n"
        + "culpa qui officia deserunt mollit anim id est laborum.";

    private static final String LOREM_IPSUM_RU_UTF8 = "Что такое Lorem Ipsum?\n"
        + "Lorem Ipsum - это текст-\"рыба\", часто используемый в печати и вэб-дизайне.\n"
        + "Lorem Ipsum является стандартной \"рыбой\" для текстов на латинице с начала XVI века.\n"
        + "В то время некий безымянный печатник создал большую коллекцию размеров и форм шрифтов,\n"
        + "используя Lorem Ipsum для распечатки образцов. Lorem Ipsum не только успешно пережил\n"
        + "без заметных изменений пять веков, но и перешагнул в электронный дизайн.\n"
        + "Его популяризации в новое время послужили публикация листов Letraset с образцами\n"
        + "Lorem Ipsum в 60-х годах и, в более недавнее время, программы электронной вёрстки\n"
        + "типа Aldus PageMaker, в шаблонах которых используется Lorem Ipsum.";

    @TempDir
    static File mailDir;

    private static Properties props;

    @BeforeAll
    public static void setUp() throws Exception {
        Mailboxes mailboxes = new Mailboxes(mailDir);
        MailServer.INSTANCE = new MailServer(mailboxes);
        MailServer.INSTANCE.setRedirectToSender(true);
        MailServer.getInstance().startSMTP(0);
        MailServer.getInstance().startPOP3(0);

        props = new Properties();
        props.setProperty("mail.send.protocol", "smtp");
        props.setProperty("mail.smtp.host", "127.0.0.1");
        props.setProperty("mail.smtp.port", String.valueOf(MailServer.getInstance().getSmtpPort()));
        props.setProperty("mail.smtp.auth", "false");
        props.setProperty("mail.store.protocol", "pop3");
        props.setProperty("mail.pop3.host", "127.0.0.1");
        props.setProperty("mail.pop3.port", String.valueOf(MailServer.getInstance().getPop3Port()));
        props.setProperty("mail.pop3.auth", "true");
    }

    @AfterAll
    public static void tearDown() throws Exception {
        MailServer.getInstance().shutdown();
    }

    @Test
    public void javamailTest() throws Exception {
        // Sending mail
        final Session session = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication("john.doe@example.com", "Pa$$word");
            }
        });
        final MimeMessage message = new MimeMessage(session);
        message.setSubject("Test message");
        message.setFrom(new InternetAddress("john.doe@example.com"));
        message.addRecipient(Message.RecipientType.TO, new InternetAddress("jane.doe@example.com", "Jane Doe"));
        message.addRecipient(Message.RecipientType.CC, new InternetAddress("john.doe@example.com"));
        message.addRecipient(Message.RecipientType.BCC, new InternetAddress("jeff.doe@example.com"));

        final Multipart multipart = new MimeMultipart();
        BodyPart bodyPart = new MimeBodyPart();
        bodyPart.setContent("Test message", "text/plain");
        multipart.addBodyPart(bodyPart);

        bodyPart = new MimeBodyPart();
        bodyPart.setContent(LOREM_IPSUM, "text/plain");
        bodyPart.setDisposition("attachment");
        bodyPart.setFileName("lorem-ipsum.txt");
        multipart.addBodyPart(bodyPart);

        bodyPart = new MimeBodyPart();
        bodyPart.setContent(LOREM_IPSUM_RU_UTF8, "text/plain; charset=utf-8");
        bodyPart.setDisposition("attachment");
        bodyPart.setFileName("lorem-ipsum.ru.txt");
        multipart.addBodyPart(bodyPart);

        message.setContent(multipart);

        Transport.send(message);

        // Receiving mail
        try (Store store = session.getStore()) {
            store.connect();
            try (Folder inbox = store.getFolder("INBOX")) {
                inbox.open(Folder.READ_WRITE);
                final Message[] messages = inbox.getMessages();
                assertNotNull(messages);
                assertTrue(messages.length >= 1);

                Message testMessage = null;
                for (Message mail : messages) {
                    if (mail.isSet(Flags.Flag.DELETED)) {
                        continue;
                    }
                    mail.setFlag(Flags.Flag.DELETED, true);
                    if (testMessage == null && "Test message".equals(mail.getSubject())) {
                        testMessage = mail;
                    }
                }
                assertNotNull(testMessage);
                final Object content = testMessage.getContent();
                assertTrue(content instanceof Multipart);
                bodyPart = ((Multipart) content).getBodyPart(0);
                assertTrue(bodyPart.getContentType().startsWith("text/plain"));
                assertEquals("Test message", bodyPart.getContent());
            }
        }
    }
}
