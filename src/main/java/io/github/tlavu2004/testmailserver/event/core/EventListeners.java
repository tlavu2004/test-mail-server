package io.github.tlavu2004.testmailserver.event.core;

import java.util.Objects;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class EventListeners {
    private static final Logger logger = LoggerFactory.getLogger(EventListeners.class);

    private EventListeners() {
    }

    /**
     * Runs the listener inline and logs a RuntimeException without interrupting delivery.
     * Listeners may be called concurrently and should return quickly.
     *
     * @param <T> notification type
     * @param listener callback to invoke for each notification
     * @return a callback that isolates listener failures
     */
    public static <T extends ServerEvent> Consumer<T> isolate(Consumer<? super T> listener) {
        Objects.requireNonNull(listener, "listener");
        return event -> {
            try {
                listener.accept(event);
            } catch (RuntimeException failure) {
                logger.warn("Listener failed for {}", event.getClass().getSimpleName(), failure);
            }
        };
    }
}
