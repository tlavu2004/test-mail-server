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

package io.github.tlavu2004.testmailserver.protocol.pop3;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;
import java.util.function.Consumer;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler.Sharable;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.Attribute;
import io.netty.util.AttributeKey;
import io.netty.util.CharsetUtil;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.tlavu2004.testmailserver.event.EventListeners;
import io.github.tlavu2004.testmailserver.event.ServerEvent;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEvent;
import io.github.tlavu2004.testmailserver.event.mailbox.MailboxEventType;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionEvent;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionLogEvent;
import io.github.tlavu2004.testmailserver.event.session.SessionEvent;
import io.github.tlavu2004.testmailserver.event.session.SessionLogEvent.Direction;
import io.github.tlavu2004.testmailserver.storage.Mailboxes;

/**
 * POP3 server handler.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
@Sharable
public class POP3Handler extends ChannelInboundHandlerAdapter {

    private static final Logger logger = LoggerFactory.getLogger(POP3Handler.class);

    private final Mailboxes mailboxes;
    private final Consumer<ServerEvent> events;

    public POP3Handler(Mailboxes mailboxes, Consumer<ServerEvent> events) {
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
        final String message = "+OK Test Mail Server\r\n";
        logger.debug(">>: {}", message.trim());
        channel.writeAndFlush(message);

        // Notify UI
        events.accept(new POP3SessionEvent(channel.id().toString(), SessionEvent.Type.CREATED));
        events.accept(new POP3SessionLogEvent(channel.id().toString(), Direction.SERVER, message));
    }

    @Override
    public void channelUnregistered(ChannelHandlerContext ctx) {
        logger.info("Client disconnected: {}", ctx.channel().remoteAddress());

        final Channel channel = ctx.channel();
        final String channelId = channel.id().toString();

        // Notify UI
        events.accept(new POP3SessionEvent(channelId, SessionEvent.Type.CLOSED));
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
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        final Channel channel = ctx.channel();
        final String channelId = channel.id().toString();
        logger.debug("<<: {}", msg);

        final String message = msg.toString();
        events.accept(new POP3SessionLogEvent(channelId, Direction.CLIENT, message));

        final Attribute<State> attr = channel.attr(AttributeKey.valueOf("state"));
        final State state = attr.get();


        String response;
        boolean closeConnection = false;
        if (message.matches("(?i)^(USER|APOP)\\s.+")) {
            state.mailbox = message.substring(5).split("\\s")[0];
            state.messages = new ArrayList<>(mailboxes.getMessages(state.mailbox));
            state.deleted.clear();
            response = "+OK\r\n";
        } else if (message.regionMatches(true, 0, "PASS ", 0, 5)) {
            if (state.mailbox == null) {
                response = "-ERR No user given\r\n";
            } else {
                response = "+OK\r\n";
            }
        } else if (message.equalsIgnoreCase("CAPA")) {
            response = "+OK\r\nUIDL\r\n.\r\n";
        } else if (message.equalsIgnoreCase("STAT")) {
            if (state.mailbox == null) {
                response = "-ERR No user given\r\n";
            } else {
                response = "+OK "
                    + state.messages.size() + " "
                    + state.messages.stream()
                    .map(file -> mailboxes.getMessage(state.mailbox, file))
                    .filter(File::exists).mapToLong(File::length).sum() + "\r\n";
            }
        } else if (message.regionMatches(true, 0, "LIST", 0, 4)) {
            if (state.mailbox == null) {
                response = "-ERR No user given\r\n";
            } else {
                response = "+OK\r\n";
                if (message.equalsIgnoreCase("LIST")) {
                    var lines = new StringBuilder(response);

                    for (int i = 0; i < state.messages.size(); i++) {
                        final String mail = state.messages.get(i);
                        if (!state.deleted.contains(mail)) {
                            lines.append(i + 1).append(' ')
                                .append(mailboxes.getMessage(state.mailbox, mail).length())
                                .append("\r\n");
                        }
                    }
                    response = lines.append(".\r\n").toString();
                } else {
                    String index = message.substring(5);
                    if (index.matches("\\d+")) {
                        int num = Integer.parseInt(index);
                        if (num > state.messages.size()) {
                            response = "-ERR Invalid message number\r\n";
                        } else {
                            final String mail = state.messages.get(num - 1);
                            if (!state.deleted.contains(mail)) {
                                response += num + " " + mailboxes.getMessage(state.mailbox,
                                    state.messages.get(num - 1)).length() + "\r\n";
                            }
                            response += ".\r\n";
                        }
                    } else {
                        response = "-ERR Invalid message number\r\n";
                    }
                }
            }
        } else if (message.equalsIgnoreCase("UIDL")) {
            if (state.mailbox == null) {
                response = "-ERR no user given\r\n";
            } else {
                var lines = new StringBuilder("+OK\r\n");
                for (int i = 0; i < state.messages.size(); i++) {
                    lines.append(i + 1).append(' ').append(state.messages.get(i)).append("\r\n");
                }
                response = lines.append(".\r\n").toString();
            }
        } else if (message.regionMatches(true, 0, "RETR ", 0, 5)) {
            if (state.mailbox == null) {
                response = "-ERR no user given\r\n";
            } else {
                String index = message.substring(5);
                if (index.matches("\\d+")) {
                    int num = Integer.parseInt(index);
                    if (num > state.messages.size()) {
                        response = "-ERR Invalid message number\r\n";
                    } else {
                        final String mail = state.messages.get(num - 1);
                        if (!state.deleted.contains(mail)) {
                            final File file = mailboxes.getMessage(state.mailbox, state.messages.get(num - 1));
                            if (file.exists() && file.canRead()) {
                                response = "+OK " + file.length() + "\r\n"
                                    + String.join("\r\n", FileUtils.readLines(file, CharsetUtil.US_ASCII))
                                    + "\r\n.\r\n";
                            } else {
                                response = "-ERR Message deleted\r\n";
                            }
                        } else {
                            response = "-ERR Message deleted\r\n";
                        }
                    }
                } else {
                    response = "-ERR Invalid message number\r\n";
                }
            }
        } else if (message.regionMatches(true, 0, "TOP ", 0, 4)) {
            if (state.mailbox == null) {
                response = "-ERR no user given\r\n";
            } else {
                String[] parts = message.substring(4).split("\\s", 2);
                String index = parts[0];
                if (index.matches("\\d+")) {
                    int num = Integer.parseInt(index);
                    if (num > state.messages.size()) {
                        response = "-ERR Invalid message number\r\n";
                    } else {
                        final String mail = state.messages.get(num - 1);
                        if (!state.deleted.contains(mail)) {
                            final File file = mailboxes.getMessage(state.mailbox, state.messages.get(num - 1));
                            if (file.exists() && file.canRead()) {
                                index = parts[1];
                                if (index.matches("\\d+")) {
                                    num = Integer.parseInt(index);
                                    var lines = new StringBuilder("+OK\r\n");
                                    // Read message headers
                                    final ListIterator<String> it = FileUtils
                                        .readLines(file, CharsetUtil.US_ASCII).listIterator();
                                    while (it.hasNext()) {
                                        final String line = it.next();
                                        lines.append(line).append("\r\n");
                                        if (line.isEmpty()) {
                                            break;
                                        }
                                    }
                                    // Read message body
                                    for (int i = 0; i < num; i++) {
                                        if (it.hasNext()) {
                                            final String line = it.next();
                                            lines.append(line).append("\r\n");
                                        } else {
                                            break;
                                        }
                                    }
                                    response = lines.append(".\r\n").toString();
                                } else {
                                    response = "-ERR Invalid lines count format\r\n";
                                }
                            } else {
                                response = "-ERR Message deleted\r\n";
                            }
                        } else {
                            response = "-ERR Message deleted\r\n";
                        }
                    }
                } else {
                    response = "-ERR Invalid message number\r\n";
                }
            }
        } else if (message.regionMatches(true, 0, "DELE ", 0, 5)) {
            if (state.mailbox == null) {
                response = "-ERR no user given\r\n";
            } else {
                String index = message.substring(5);
                if (index.matches("\\d+")) {
                    int num = Integer.parseInt(index);
                    if (num > state.messages.size()) {
                        response = "-ERR Invalid message number\r\n";
                    } else {
                        final String mail = state.messages.get(num - 1);
                        if (!state.deleted.contains(mail)) {
                            state.deleted.add(mail);
                            response = "+OK\r\n";
                        } else {
                            response = "-ERR Message deleted\r\n";
                        }
                    }
                } else {
                    response = "-ERR Invalid message number\r\n";
                }
            }
        } else if (message.equalsIgnoreCase("RSET")) {
            if (state.mailbox == null) {
                response = "-ERR no user given\r\n";
            } else {
                state.deleted.clear();
                response = "+OK\r\n";
            }
        } else if (message.equalsIgnoreCase("NOOP")) {
            response = "+OK\r\n";
        } else if (message.equalsIgnoreCase("QUIT")) {
            response = "+OK\r\n";
            // Remove deleted files
            state.deleted.stream()
                .map(mail -> mailboxes.getMessage(state.mailbox, mail))
                .filter(File::exists)
                .forEach(file -> {
                    if (file.delete()) {
                        events.accept(new MailboxEvent(state.mailbox, file.getName(), MailboxEventType.DELETED));
                    }
                });
            closeConnection = true;
        } else {
            response = "-ERR Not implemented\r\n";
        }
        logger.debug(">>: {}", response.trim());
        channel.writeAndFlush(response);
        events.accept(new POP3SessionLogEvent(channelId, Direction.SERVER, response));

        if (closeConnection) {
            ctx.close();
        }
    }

    /**
     * POP3 session state.
     */
    private static class State {
        private String mailbox;
        private List<String> messages;
        private final List<String> deleted = new ArrayList<>();
    }
}
