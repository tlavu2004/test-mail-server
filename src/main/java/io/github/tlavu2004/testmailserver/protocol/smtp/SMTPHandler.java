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

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler.Sharable;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.Attribute;
import io.netty.util.AttributeKey;
import io.netty.util.CharsetUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.tlavu2004.testmailserver.event.core.EventListeners;
import io.github.tlavu2004.testmailserver.event.core.ServerEvent;
import io.github.tlavu2004.testmailserver.event.session.SessionEvent;
import io.github.tlavu2004.testmailserver.event.session.SessionLogEvent.Direction;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionLogEvent;
import io.github.tlavu2004.testmailserver.storage.Mailboxes;

/**
 * SMTP server handler.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
@Sharable
public class SMTPHandler extends ChannelInboundHandlerAdapter {

    private static final Logger logger = LoggerFactory.getLogger(SMTPHandler.class);
    private static final Pattern RCPT_PATTERN = Pattern.compile("^.*<([^>]+)>$");

    private final Mailboxes mailboxes;
    private final Consumer<ServerEvent> events;
    private final BooleanSupplier redirectToSender;

    public SMTPHandler(Mailboxes mailboxes, Consumer<ServerEvent> events) {
        this(mailboxes, events, () -> false);
    }

    public SMTPHandler(Mailboxes mailboxes, Consumer<ServerEvent> events, BooleanSupplier redirectToSender) {
        this.redirectToSender = redirectToSender;
        this.mailboxes = mailboxes;
        this.events = EventListeners.isolate(events);
    }

    @Override
    public void channelRegistered(ChannelHandlerContext ctx) {
        final Channel channel = ctx.channel();
        logger.info("Client connected: {}", channel.remoteAddress());

        final Attribute<State> state = channel.attr(AttributeKey.valueOf("state"));
        state.set(new State());

        // Send greetings
        final String message = "220 Test Mail Server\r\n";
        logger.debug(">>: {}", message.trim());
        channel.writeAndFlush(message);

        // Notify UI
        events.accept(new SMTPSessionEvent(channel.id().toString(), SessionEvent.Type.CREATED));
        events.accept(new SMTPSessionLogEvent(channel.id().toString(), Direction.SERVER, message));
    }

    @Override
    public void channelUnregistered(ChannelHandlerContext ctx) {
        logger.info("Client disconnected: {}", ctx.channel().remoteAddress());

        final Channel channel = ctx.channel();
        final String channelId = channel.id().toString();

        final Attribute<State> attr = channel.attr(AttributeKey.valueOf("state"));
        final State state = attr.getAndSet(null);
        try {
            if (state != null) {
                discardMessage(state.stream, state.file);
            }
        } finally {
            events.accept(new SMTPSessionEvent(channelId, SessionEvent.Type.CLOSED));
        }
    }

    static void discardMessage(OutputStream stream, File file) {
        try {
            if (stream != null) {
                stream.close();
            }
        } catch (IOException ex) {
            logger.error("Could not close temporary message '{}'", file, ex);
        } finally {
            if (file != null) {
                try {
                    Files.deleteIfExists(file.toPath());
                } catch (IOException | SecurityException ex) {
                    logger.error("Could not delete temporary message '{}'", file, ex);
                }
            }
        }
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
        if (event instanceof IdleStateEvent idleStateEvent) {
            if (idleStateEvent.state() == IdleState.READER_IDLE) {
                logger.info("Closing client connection {} because Keep-Alive timeout has expired",
                    ctx.channel().remoteAddress());
                ctx.close();
            }
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception {
        super.exceptionCaught(ctx, cause);
        ctx.close();
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        final Channel channel = ctx.channel();
        final String channelId = channel.id().toString();
        final String message = msg.toString();
        final String display = new String(message.getBytes(CharsetUtil.ISO_8859_1), CharsetUtil.UTF_8);
        logger.debug("<<: {}", display);
        events.accept(new SMTPSessionLogEvent(channelId, Direction.CLIENT, display));

        final Attribute<State> attr = channel.attr(AttributeKey.valueOf("state"));
        final State state = attr.get();

        String response;
        boolean closeConnection = false;
        if (state.data) {
            // Reading data
            if (message.equals(".")) {
                state.data = false;
                final long length = state.close();
                if (state.file != null) {
                    final Set<String> files = mailboxes
                        .addMessage(state.from, state.to, state.file, redirectToSender.getAsBoolean());
                    logger.info("Message saved to {}", files);
                }
                response = "250 " + length + " bytes accepted\r\n";
            } else {
                // Remove the SMTP transparency dot before storing the line.
                state.data((message.startsWith("..") ? message.substring(1) : message) + "\r\n");
                return;
            }
        } else {
            if (message.matches("(?i)^(HELO|EHLO).*")) {
                response = "250 OK\r\n";
            } else if (message.regionMatches(true, 0, "MAIL FROM:", 0, 10)) {
                final String from = message.substring(10).trim();
                if (from.isEmpty()) {
                    response = "550 no sender given\r\n";
                } else {
                    final Matcher matcher = RCPT_PATTERN.matcher(from);
                    state.from = (matcher.matches() ? matcher.group(1) : from).trim();
                    if (state.from.startsWith("<") && state.from.endsWith(">")) {
                        state.from = state.from.substring(1, state.from.length() - 1);
                    }
                    response = "250 sender " + state.from + " OK\r\n";
                }
            } else if (message.regionMatches(true, 0, "RCPT TO:", 0, 8)) {
                String recipient = message.substring(8).trim();
                if (recipient.isEmpty()) {
                    response = "550 no recipient given\r\n";
                } else {
                    state.to.add(recipient);
                    response = "250 recipient " + recipient + " OK\r\n";
                }
            } else if (message.equalsIgnoreCase("DATA")) {
                if (state.from == null) {
                    response = "550 no sender given\r\n";
                } else if (state.to.isEmpty()) {
                    response = "554 no recipients given\r\n";
                } else {
                    state.data = true;
                    response = "354 enter mail, end with line containing only \".\"\r\n";
                }
            } else if (message.equalsIgnoreCase("NOOP")) {
                response = "250 OK\r\n";
            } else if (message.equalsIgnoreCase("QUIT")) {
                response = "221 Closing connection\r\n";
                closeConnection = true;
            } else {
                response = "500 ERROR\r\n";
            }
        }
        logger.debug(">>: {}", response.trim());
        channel.writeAndFlush(response);
        events.accept(new SMTPSessionLogEvent(channelId, Direction.SERVER, response));

        if (closeConnection) {
            ctx.close();
        }
    }

    /**
     * SMTP session state.
     */
    private static class State {
        private final List<String> to = new ArrayList<>();
        private String from;
        private File file;
        private FileOutputStream stream;
        private boolean data;

        /**
         * Append data to temporary file.
         *
         * @param message data to append
         */
        private void data(String message) {
            try {
                if (file == null) {
                    file = File.createTempFile("mail", ".msg");
                    stream = new FileOutputStream(file);
                }
                stream.write(message.getBytes(CharsetUtil.ISO_8859_1));
            } catch (IOException ex) {
                logger.error("Could not write data to file '{}': {}", file, ex.getMessage());
                throw new RuntimeException(ex);
            }
        }

        /**
         * Close temporary file.
         *
         * @return the length in bytes of file.
         */
        private long close() {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException ex) {
                    logger.error("Could not close file '{}': {}", file, ex.getMessage());
                    throw new RuntimeException(ex);
                }
            }
            stream = null;
            if (file != null) {
                return file.length();
            }
            return 0;
        }
    }
}
