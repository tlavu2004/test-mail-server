package io.github.tlavu2004.testmailserver.support;

import java.util.List;
import java.util.function.Predicate;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

/** Capture only the failures injected by the current test, including Netty worker events. */
public final class ExpectedLogs extends ListAppender<ILoggingEvent> implements AutoCloseable {
    private final Logger logger;
    private final Logger root;
    private final boolean additive;
    private final Predicate<ILoggingEvent> expected;

    public ExpectedLogs(Class<?> source, Predicate<ILoggingEvent> expected) {
        this.expected = expected;
        logger = (Logger) LoggerFactory.getLogger(source);
        root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        additive = logger.isAdditive();
        setContext(logger.getLoggerContext());
        start();
        logger.addAppender(this);
        logger.setAdditive(false);
    }

    @Override
    protected synchronized void append(ILoggingEvent event) {
        if (expected.test(event)) {
            super.append(event);
        } else if (additive) {
            // The test console is attached to the root. Keep unrelated diagnostics visible.
            root.callAppenders(event);
        }
    }

    public synchronized List<ILoggingEvent> snapshot() {
        return List.copyOf(list);
    }

    public static Throwable cause(ILoggingEvent event) {
        return event.getThrowableProxy() instanceof ThrowableProxy proxy ? proxy.getThrowable() : null;
    }

    @Override
    public void close() {
        logger.setAdditive(additive);
        logger.detachAppender(this);
        stop();
    }
}
