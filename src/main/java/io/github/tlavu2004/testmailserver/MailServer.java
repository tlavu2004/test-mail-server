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

package io.github.tlavu2004.testmailserver;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.function.Consumer;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInboundHandler;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.DelimiterBasedFrameDecoder;
import io.netty.handler.codec.Delimiters;
import io.netty.handler.codec.string.StringDecoder;
import io.netty.handler.codec.string.StringEncoder;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.util.CharsetUtil;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.MissingArgumentException;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import org.apache.commons.cli.UnrecognizedOptionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.tlavu2004.testmailserver.cli.CliOutput;
import io.github.tlavu2004.testmailserver.event.core.ServerEvent;
import io.github.tlavu2004.testmailserver.network.DaemonEventLoopGroup;
import io.github.tlavu2004.testmailserver.protocol.pop3.POP3Handler;
import io.github.tlavu2004.testmailserver.protocol.smtp.SMTPHandler;
import io.github.tlavu2004.testmailserver.storage.Mailboxes;
import io.github.tlavu2004.testmailserver.ui.application.Application;
import io.github.tlavu2004.testmailserver.ui.event.UIEventBus;
import io.github.tlavu2004.testmailserver.ui.i18n.I18n;

/**
 * Mail server.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public class MailServer {

    private static final Logger logger = LoggerFactory.getLogger(MailServer.class);
    private static MailServer INSTANCE; // Shared only by the desktop launcher and JavaFX panes.
    //
    private final EventLoopGroup bossGroup = new DaemonEventLoopGroup("listener-");
    private final EventLoopGroup workerGroup = new DaemonEventLoopGroup("worker-");
    private final Mailboxes mailboxes;
    private volatile boolean redirectToSender;
    //
    private int smtpPort = 2500;
    private Channel smtpChannel;
    private int pop3Port = 1100;
    private Channel pop3Channel;
    private final Consumer<ServerEvent> events;

    /**
     * Uses the supplied store without listening to protocol events.
     * To observe sessions, logs and POP3 deletions, use
     * {@link #MailServer(Mailboxes, Consumer)}.
     *
     * @param mailboxes user mailboxes manager
     */
    public MailServer(Mailboxes mailboxes) {
        this(mailboxes, event -> { });
    }

    /**
     * Routes both mailbox and session notifications to one per-server listener.
     *
     * @param directory storage root
     * @param events thread-safe listener invoked on network worker threads
     */
    public MailServer(File directory, Consumer<ServerEvent> events) {
        this(new Mailboxes(directory, events), events);
    }

    /**
     * Uses an existing store and forwards events emitted by both protocol handlers.
     * The store keeps its own listener for message creation. Pass the same listener
     * to both constructors to collect all events in one place.
     *
     * @param mailboxes existing mailbox store
     * @param events thread-safe listener for sessions, logs and POP3 deletions
     */
    public MailServer(Mailboxes mailboxes, Consumer<ServerEvent> events) {
        this.mailboxes = mailboxes;
        this.events = events;
    }

    public static MailServer getInstance() {
        return INSTANCE;
    }

    private static Options createOptions(File mailboxesDir) {
        final Options options = new Options();
        options.addOption("h", "help", false, I18n.get("cli.help"));
        options.addOption("l", "language", true, I18n.get("cli.language"));
        options.addOption(null, "set-language", true, I18n.get("cli.setLanguage"));
        options.addOption("s", "smtp-port", true, I18n.get("cli.smtp"));
        options.addOption("sr", "smtp-redirect", false, I18n.get("cli.redirect"));
        options.addOption("p", "pop3-port", true, I18n.get("cli.pop3"));
        options.addOption("c", "console", false, I18n.get("cli.console"));
        options.addOption("m", "mail-dir", true, I18n.get("cli.directory").formatted(mailboxesDir.getPath()));
        return options;
    }

    private static String optionName(Option option) {
        return option.getOpt() == null ? "--" + option.getLongOpt() : "-" + option.getOpt();
    }

    private static void printHelp(File directory) {
        var output = new StringBuilder(I18n.get("cli.usage")).append(System.lineSeparator());
        for (var option : createOptions(directory).getOptions()) {
            var label = optionName(option) + (option.getOpt() == null ? "" : ", --" + option.getLongOpt())
                + (option.hasArg() ? " " + I18n.get("cli.value") : "");
            output.append("  %-32s %s%n".formatted(label, option.getDescription()));
        }
        CliOutput.write(System.out, output.toString());
    }

    private static void argumentError(String message, File directory) {
        CliOutput.write(System.err, message + System.lineSeparator());
        printHelp(directory);
        System.exit(2);
    }

    // A parse failure can precede the language option. Recover it for diagnostics.
    private static void selectDiagnosticLanguage(String[] args) {
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--".equals(arg)) {
                break;
            }
            if (("-l".equals(arg) || "--language".equals(arg)) && i + 1 < args.length) {
                I18n.selectLanguage(args[i + 1]);
                return;
            }
            if (arg.startsWith("--language=")) {
                I18n.selectLanguage(arg.substring("--language=".length()));
                return;
            }
        }
    }

    private static int port(CommandLine command, String option) {
        if (!command.hasOption(option)) {
            return 0;
        }
        String value = command.getOptionValue(option);
        if (value.matches("[0-9]{1,5}")) {
            int port = Integer.parseInt(value);
            if (port <= 65535) {
                return port;
            }
        }
        throw new IllegalArgumentException(I18n.get("cli.portError").formatted(option, value));
    }

    /**
     * Application entry-point.
     *
     * @param args command line arguments
     * @throws Exception if any
     */
    public static void main(String[] args) throws Exception {
        // Git Bash can interrupt Maven without forwarding Ctrl+C to its forked JVM.
        if (Boolean.getBoolean("testmailserver.exitWithParent")) {
            ProcessHandle.current().parent().ifPresentOrElse(
                parent -> parent.onExit().thenRun(() -> System.exit(130)),
                () -> System.exit(130));
        }

        File mailboxesDir = new File(
            System.getProperty("user.dir", System.getProperty("user.home")), ".test-mail-server");

        I18n.loadPreference();
        final CommandLine cmdLine;
        final int smtpPort;
        final int pop3Port;
        try {
            cmdLine = new DefaultParser().parse(createOptions(mailboxesDir), args);
            if (cmdLine.hasOption("l")) {
                I18n.selectLanguage(cmdLine.getOptionValue("l"));
            }
            if (cmdLine.hasOption("set-language") && cmdLine.getOptions().length != 1) {
                throw new IllegalArgumentException(I18n.get("cli.setLanguageAlone"));
            }
            if (cmdLine.hasOption("h")) {
                printHelp(mailboxesDir);
                return;
            }
            if (!cmdLine.getArgList().isEmpty()) {
                throw new IllegalArgumentException(I18n.get("cli.unexpected").formatted(cmdLine.getArgs()[0]));
            }
            if (cmdLine.hasOption("set-language")) {
                I18n.selectLanguage(cmdLine.getOptionValue("set-language"));
                try {
                    I18n.rememberLanguage();
                } catch (IOException | SecurityException ex) {
                    CliOutput.write(System.err, I18n.get("language.saveError") + System.lineSeparator());
                    System.exit(1);
                    return;
                }
                CliOutput.write(System.out, I18n.get("cli.languageSaved").formatted(I18n.language())
                    + System.lineSeparator());
                return;
            }
            smtpPort = port(cmdLine, "s");
            pop3Port = port(cmdLine, "p");
            if (cmdLine.hasOption("c") && smtpPort == 0 && pop3Port == 0) {
                throw new IllegalArgumentException(I18n.get("cli.noPorts"));
            }
        } catch (ParseException ex) {
            try {
                selectDiagnosticLanguage(args);
            } catch (IllegalArgumentException ignored) {
                // Keep the saved or system language for malformed language options.
            }
            String message = switch (ex) {
                case MissingArgumentException missing ->
                    I18n.get("cli.missing").formatted(optionName(missing.getOption()));
                case UnrecognizedOptionException unknown -> I18n.get("cli.unknown").formatted(unknown.getOption());
                default -> I18n.get("cli.invalid");
            };
            argumentError(message, mailboxesDir);
            return;
        } catch (IllegalArgumentException ex) {
            argumentError(ex.getMessage(), mailboxesDir);
            return;
        }

        mailboxesDir = new File(cmdLine.getOptionValue("m", mailboxesDir.getPath()));
        if (!mailboxesDir.exists()) {
            if (!mailboxesDir.mkdirs()) {
                logger.error("Could not create directory '{}'", mailboxesDir.getAbsolutePath());
                return;
            }
        }
        final Consumer<ServerEvent> events = cmdLine.hasOption("c") ? event -> { } : UIEventBus::post;
        final MailServer server = new MailServer(mailboxesDir, events);
        server.setRedirectToSender(cmdLine.hasOption("sr"));

        if (smtpPort > 0) {
            server.startSMTP(smtpPort);
        }
        if (pop3Port > 0) {
            server.startPOP3(pop3Port);
        }

        if (!cmdLine.hasOption("c")) {
            // Start the GUI
            INSTANCE = server;
            Application.launch(Application.class, args);
        } else {
            // Add shutdown hook
            Runtime.getRuntime().addShutdownHook(new Thread(server::shutdown));
            // Wait for channels
            if (server.smtpChannel != null) {
                server.smtpChannel.closeFuture().sync();
            }
            if (server.pop3Channel != null) {
                server.pop3Channel.closeFuture().sync();
            }
        }
    }

    /**
     * Tests if SMTP server started.
     *
     * @return {@code true} if SMTP started and alive
     */
    public boolean isSMTPStarted() {
        return smtpChannel != null && smtpChannel.isActive();
    }

    /**
     * Starts the SMTP server on the given port.
     *
     * @param port port to listen to
     * @throws Exception if any
     */
    public void startSMTP(int port) throws Exception {
        stopSMTP();
        logger.info("Starting SMTP server on port {}...", port);
        smtpChannel = startChannel(port, new SMTPHandler(mailboxes, events, this::isRedirectToSender));
        smtpPort = ((InetSocketAddress) smtpChannel.localAddress()).getPort();
        logger.info("SMTP server started on port {}", smtpPort);
    }

    /**
     * Stops the SMTP server.
     */
    public void stopSMTP() {
        if (isSMTPStarted()) {
            logger.info("Stopping SMTP server...");
            stopChannel(smtpChannel);
            smtpChannel = null;
        }
    }

    public int getSmtpPort() {
        return smtpPort;
    }

    /**
     * Tests if POP3 server started.
     *
     * @return {@code true} if POP3 started and alive
     */
    public boolean isPOP3Started() {
        return pop3Channel != null && pop3Channel.isActive();
    }

    /**
     * Starts the POP3 server on the given port.
     *
     * @param port port to listen to
     * @throws Exception if any
     */
    public void startPOP3(int port) throws Exception {
        stopPOP3();
        logger.info("Starting POP3 server on port {}...", port);
        pop3Channel = startChannel(port, new POP3Handler(mailboxes, events));
        pop3Port = ((InetSocketAddress) pop3Channel.localAddress()).getPort();
        logger.info("POP3 server started on port {}", pop3Port);
    }

    /**
     * Stops the POP3 server.
     */
    public void stopPOP3() {
        if (isPOP3Started()) {
            logger.info("Stopping POP3 server...");
            stopChannel(pop3Channel);
            pop3Channel = null;
        }
    }

    public int getPop3Port() {
        return pop3Port;
    }

    private void stopChannel(Channel channel) {
        if (channel != null && channel.isActive()) {
            channel.close();
        }
    }

    public boolean isRedirectToSender() {
        return redirectToSender;
    }

    public void setRedirectToSender(boolean redirectToSender) {
        this.redirectToSender = redirectToSender;
    }

    public Mailboxes getMailboxes() {
        return mailboxes;
    }

    /**
     * Shuts down all servers and close all listening sockets.
     */
    public void shutdown() {
        stopChannel(smtpChannel);
        stopChannel(pop3Channel);

        bossGroup.shutdownGracefully();
        workerGroup.shutdownGracefully();
    }

    /**
     * Adds and starts a new server.
     *
     * @param port    TCP port to listen to
     * @param handler server handler
     * @return server channel
     */
    private Channel startChannel(int port, ChannelInboundHandler handler) throws Exception {
        return new ServerBootstrap()
            .group(bossGroup, workerGroup)
            .channel(NioServerSocketChannel.class)
            .childHandler(new ChannelInitializer<SocketChannel>() {
                @Override
                protected void initChannel(SocketChannel channel) {
                    // Keep alive timeout
                    channel.pipeline().addLast("keepAliveHandler",
                        new IdleStateHandler(60, 30, 0));
                    // Decode delimiter-separated lines
                    channel.pipeline().addLast("frameDecoder",
                        new DelimiterBasedFrameDecoder(16384, Delimiters.lineDelimiter()));
                    // Map each octet to one character so MIME payloads round-trip without transcoding.
                    channel.pipeline().addLast("stringDecoder",
                        new StringDecoder(CharsetUtil.ISO_8859_1));
                    // Encode outgoing strings
                    channel.pipeline().addLast("stringEncoder", new StringEncoder(CharsetUtil.ISO_8859_1));
                    // Protocol handler
                    channel.pipeline().addLast(handler);
                }
            })
            .option(ChannelOption.SO_BACKLOG, 128)
            .childOption(ChannelOption.SO_KEEPALIVE, true)
            .bind(port)
            .sync()
            .channel();
    }
}
