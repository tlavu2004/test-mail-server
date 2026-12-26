package io.github.tlavu2004.testmailserver.integration;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeUtility;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ProtocolTestSupport {
    private ProtocolTestSupport() {
    }

    static void checkDeliveries(int smtp, int pop, Path mailbox) throws IOException, MessagingException {
        for (String encoding : List.of("7bit", "8bit", "base64", "quoted-printable")) {
            String body = (encoding.equals("7bit") ? "Plain ASCII" : "Hello, tiếng Việt, Привет 👋")
                + "\r\n.\r\n.more\r\n..last\r\n";
            checkDelivery(smtp, pop, mailbox, encoding, body);
        }
    }

    static void checkDelivery(int smtp, int pop, Path mailbox, String encoding, String body)
            throws IOException, MessagingException {
        String recipient = encoding + "@example.com";
        String headers = "Subject: Round trip\r\nContent-Type: text/plain; charset=UTF-8\r\n"
                + "Content-Transfer-Encoding: " + encoding + "\r\n\r\n";
        var encoded = new ByteArrayOutputStream();
        try (var encoder = MimeUtility.encode(encoded, encoding)) {
            encoder.write(body.getBytes(UTF_8));
        }
        String wireBody = encoded.toString(ISO_8859_1);
        if (!wireBody.endsWith("\r\n")) {
            wireBody += "\r\n";
        }
        String data = headers + wireBody;
        try (var client = new Connection(smtp)) {
            client.expect("220");
            client.command("EHLO localhost", "250");
            client.command("MAIL FROM:<sender@example.com>", "250");
            client.command("RCPT TO:<" + recipient + ">", "250");
            client.command("DATA", "354");
            client.commandBytes(data.replace("\r\n.", "\r\n..") + ".", "250");
            client.command("QUIT", "221");
        }
        byte[] expected = data.getBytes(ISO_8859_1);
        try (var files = Files.list(mailbox.resolve(recipient))) {
            var messages = files.filter(file -> file.toString().endsWith(".msg")).toList();
            assertEquals(1, messages.size());
            assertArrayEquals(expected, Files.readAllBytes(messages.getFirst()));
        }
        try (var inbox = new Connection(pop)) {
            inbox.expect("+OK");
            inbox.command("USER " + recipient, "+OK");
            inbox.command("PASS test", "+OK");
            inbox.commandExact("STAT", "+OK 1 " + expected.length);
            inbox.command("TOP 1 0", "+OK");
            assertEquals(headers, inbox.readMessage());
            inbox.command("TOP 1 1", "+OK");
            assertEquals(headers + wireBody.substring(0, wireBody.indexOf("\r\n") + 2), inbox.readMessage());
            inbox.command("RETR 1", "+OK " + expected.length);
            String retrieved = inbox.readMessage();
            assertArrayEquals(expected, retrieved.getBytes(ISO_8859_1));
            try (var decoded = MimeUtility.decode(
                    new ByteArrayInputStream(retrieved.substring(headers.length()).getBytes(ISO_8859_1)),
                    encoding)) {
                assertArrayEquals(body.getBytes(UTF_8), decoded.readAllBytes());
            }
            inbox.command("QUIT", "+OK");
        }
    }

    static final class Connection implements AutoCloseable {
        private final Socket socket = new Socket();
        final BufferedReader reader;

        Connection(int port) throws IOException {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 2000);
            socket.setSoTimeout(5000);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), ISO_8859_1));
        }

        void send(String text) throws IOException {
            socket.getOutputStream().write((text + "\r\n").getBytes(UTF_8));
        }

        void command(String text, String expected) throws IOException {
            send(text);
            expect(expected);
        }

        void commandBytes(String text, String expected) throws IOException {
            socket.getOutputStream().write((text + "\r\n").getBytes(ISO_8859_1));
            expect(expected);
        }

        void commandExact(String text, String expected) throws IOException {
            socket.getOutputStream().write((text + "\r\n").getBytes(UTF_8));
            assertEquals(expected, reader.readLine());
        }

        String readMessage() throws IOException {
            var result = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.equals(".")) {
                    return result.toString();
                }
                result.append(line.startsWith("..") ? line.substring(1) : line).append("\r\n");
            }
            throw new IOException("POP3 disconnected before the message terminator");
        }

        void expect(String prefix) throws IOException {
            String reply = reader.readLine();
            assertTrue(reply != null && reply.startsWith(prefix), "Expected " + prefix + ", got " + reply);
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
