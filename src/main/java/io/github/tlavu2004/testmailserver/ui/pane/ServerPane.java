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

package io.github.tlavu2004.testmailserver.ui.pane;

import java.net.BindException;
import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ObservableList;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import org.slf4j.LoggerFactory;

import io.github.tlavu2004.testmailserver.event.session.SessionLogEvent;
import io.github.tlavu2004.testmailserver.event.session.SessionLogEvent.Direction;
import io.github.tlavu2004.testmailserver.ui.event.UIEventBus;
import io.github.tlavu2004.testmailserver.ui.i18n.FxMessages;
import io.github.tlavu2004.testmailserver.ui.i18n.I18n;

/**
 * Base class for SMTP and POP3 server pane.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
abstract class ServerPane extends BorderPane {

    private static String resourceUrl(String path) {
        return Objects.requireNonNull(ServerPane.class.getResource(path), path).toExternalForm();
    }

    /**
     * Maximum inactive sessions in sessions list.
     */
    private static final int SESSION_VIEW_MAXSIZE = 100;
    /**
     * Maximum log records in log view.
     */
    private static final int LOG_VIEW_MAXSIZE = 10000;

    protected final BooleanProperty startedProperty = new SimpleBooleanProperty();

    protected final HBox titlePane;
    protected final Label title;
    protected final TextField portField;
    protected final Hyperlink startStopButton;
    private final ListView<SessionViewItem> sessionsView;
    protected final ListView<SessionLogEvent> logView;

    /**
     * Creates a server pane.
     *
     * @param serverTitle localized server heading
     * @param portTooltip localized protocol-specific port hint
     */
    protected ServerPane(Label serverTitle, Tooltip portTooltip) {
        getStyleClass().add("server-pane");

        // Top pane
        titlePane = new HBox();
        titlePane.getStyleClass().add("title-pane");

        title = serverTitle;
        title.getStyleClass().add("title");
        title.prefWidthProperty().bind(titlePane.widthProperty());
        titlePane.getChildren().add(title);

        portField = new TextField();
        portField.getStyleClass().add("port-field");
        portField.textProperty().addListener((_, _, newValue) -> {
            if (!newValue.matches("[0-9]*")) {
                portField.setText(newValue.replaceAll("\\D", ""));
            }
        });
        portField.setPrefWidth(60);
        portField.minWidthProperty().bind(portField.prefWidthProperty());
        portField.setTooltip(portTooltip);
        portField.disableProperty().bind(startedProperty);

        final Label portTitle = FxMessages.label("server.port.title");
        portTitle.setLabelFor(portField);
        portTitle.setMinWidth(Region.USE_PREF_SIZE);
        portTitle.setTooltip(portField.getTooltip());
        titlePane.getChildren().add(portTitle);

        titlePane.getChildren().add(portField);

        final Image startImage = new Image(resourceUrl("/icons/actions/start.png"));
        final Tooltip startTooltip = FxMessages.tooltip("server.start.tooltip");

        final Image stopImage = new Image(resourceUrl("/icons/actions/stop.png"));
        final Tooltip stopTooltip = FxMessages.tooltip("server.stop.tooltip");

        startStopButton = new Hyperlink();
        startStopButton.setGraphic(new ImageView(startImage));
        startStopButton.setTooltip(startTooltip);
        startStopButton.getStyleClass().add("start-stop-button");
        startStopButton.setMinSize(startImage.getWidth(), startImage.getHeight());
        startStopButton.setOnAction(_ -> startStopServer(!startedProperty.get()));
        startedProperty.addListener((_, _, newValue) -> {
            final Image image = newValue ? stopImage : startImage;
            startStopButton.setGraphic(new ImageView(image));
            startStopButton.setTooltip(newValue ? stopTooltip : startTooltip);
        });
        titlePane.getChildren().add(startStopButton);

        Label gap = new Label();
        titlePane.getChildren().add(gap);

        setTop(titlePane);

        // Sessions list and session log
        logView = new ListView<>();
        logView.setCellFactory(_ -> new LogViewCell());
        setCenter(logView);

        sessionsView = new ListView<>();
        sessionsView.setCellFactory(_ -> new SessionViewCell());
        sessionsView.getSelectionModel().selectedItemProperty().addListener((_, _, newValue) -> {
            logView.getItems().clear();
            logView.getItems().addAll(newValue.events);
        });
        sessionsView.setPrefWidth(150);
        setLeft(sessionsView);

        UIEventBus.register(this);
    }

    /**
     * Starts or stops the server.
     *
     * @param start {@code true} to start the server
     */
    protected void startStopServer(boolean start) {
        if (!start) {
            stopServer();
            startedProperty.set(false);
            return;
        }

        String input = portField.getText();
        var logger = LoggerFactory.getLogger(getClass());
        final int port;
        try {
            port = Integer.parseInt(input);
            if (port < 0 || port > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            logger.warn("Invalid port '{}'. Expected a number from 0 to 65535.", input);
            showStartError();
            return;
        }

        try {
            startServer(port);
            startedProperty.set(true);
        } catch (BindException ex) {
            logger.error("Could not bind port {}: {}", port, ex.getMessage());
            logger.debug("Server bind failure", ex);
            showStartError();
        } catch (Exception ex) {
            logger.error("Could not start server on port {}", port, ex);
            showStartError();
        }
    }

    private void showStartError() {
        final Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(I18n.get("server.error.title"));
        alert.setHeaderText(I18n.get("server.error.header"));
        alert.setContentText(I18n.get("server.error.hint"));
        alert.getButtonTypes().setAll(new ButtonType(I18n.get("server.error.close"), ButtonBar.ButtonData.OK_DONE));
        alert.showAndWait();
    }

    protected void onSessionCreated(String sessionId) {
        final ObservableList<SessionViewItem> sessions = sessionsView.getItems();
        final SessionViewItem session = new SessionViewItem(sessionId);
        if (!sessions.contains(session)) {
            sessions.addFirst(session);
            // remove old closed sessions
            if (sessions.size() > SESSION_VIEW_MAXSIZE) {
                final ListIterator<SessionViewItem> it = sessions.listIterator(sessions.size());
                while (sessions.size() > SESSION_VIEW_MAXSIZE && it.hasPrevious()) {
                    final SessionViewItem item = it.previous();
                    if (!item.active) {
                        it.remove();
                    }
                }
            }
            if (sessionsView.getSelectionModel().isEmpty()) {
                sessionsView.getSelectionModel().select(session);
            }
        }
    }

    protected void onSessionClosed(String sessionId) {
        SessionViewItem session = new SessionViewItem(sessionId);
        int index = sessionsView.getItems().indexOf(session);
        if (index >= 0) {
            session = sessionsView.getItems().get(index);
            if (session.events.isEmpty()) {
                sessionsView.getItems().remove(session);
            } else {
                session.active = false;
                sessionsView.refresh();
            }
        }
    }

    protected void onSessionMessage(SessionLogEvent event) {
        SessionViewItem session = new SessionViewItem(event.sessionId);
        int index = sessionsView.getItems().indexOf(session);
        if (index >= 0) {
            session = sessionsView.getItems().get(index);
            // Append log to tail
            session.events.add(event);
            while (session.events.size() > LOG_VIEW_MAXSIZE) {
                session.events.removeFirst();
            }
            // Update log view if the current session is selected
            if (session.equals(sessionsView.getSelectionModel().getSelectedItem())) {
                logView.getItems().clear();
                logView.getItems().addAll(session.events);
                logView.scrollTo(event);
            }
        }
    }

    /**
     * Starts the server. Must be implemented in derived classes.
     *
     * @param port TCP port to listen to
     */
    protected abstract void startServer(int port) throws Exception;

    /**
     * Stops the server.
     */
    protected abstract void stopServer();

    /**
     * Session ListView item element.
     */
    private static class SessionViewItem {
        private final List<SessionLogEvent> events;
        private final String sessionId;
        private boolean active;

        public SessionViewItem(String sessionId) {
            this.sessionId = sessionId;
            this.active = true;
            events = new ArrayList<>();
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (other instanceof SessionViewItem that) {
                return Objects.equals(sessionId, that.sessionId);
            } else if (other instanceof String) {
                return Objects.equals(sessionId, other);
            }
            return false;
        }

        @Override
        public int hashCode() {
            return Objects.hash(sessionId);
        }
    }

    private static class SessionViewCell extends ListCell<SessionViewItem> {

        private static final Image active = new Image(
            resourceUrl("/icons/status/active.png"));
        private static final Image closed = new Image(
            resourceUrl("/icons/status/closed.png"));

        private final ImageView imageView = new ImageView();

        @Override
        protected void updateItem(SessionViewItem item, boolean empty) {
            super.updateItem(item, empty);
            if (empty) {
                setText(null);
                setGraphic(null);
            } else {
                imageView.setImage(item.active ? active : closed);
                setText(item.sessionId);
                setGraphic(imageView);
            }
        }
    }

    private static class LogViewCell extends ListCell<SessionLogEvent> {

        private static final Image server = new Image(
            resourceUrl("/icons/direction/right.png"));
        private static final Image client = new Image(
            resourceUrl("/icons/direction/left.png"));

        private final ImageView imageView = new ImageView();

        @Override
        protected void updateItem(SessionLogEvent item, boolean empty) {
            super.updateItem(item, empty);
            if (empty) {
                setText(null);
                setGraphic(null);
            } else {
                setText(item.log.trim());
                imageView.setImage(item.direction == Direction.SERVER ? server : client);
                setGraphic(imageView);
            }
        }
    }
}
