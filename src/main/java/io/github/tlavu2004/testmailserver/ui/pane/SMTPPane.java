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

import com.google.common.eventbus.Subscribe;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;

import io.github.tlavu2004.testmailserver.MailServer;
import io.github.tlavu2004.testmailserver.event.session.SessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionEvent;
import io.github.tlavu2004.testmailserver.event.smtp.SMTPSessionLogEvent;
import io.github.tlavu2004.testmailserver.ui.I18n;

/**
 * SMTP server pane.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public final class SMTPPane extends ServerPane {

    /**
     * Creates an SMTP server pane.
     */
    public SMTPPane() {
        super(I18n.get("smtp.title"), I18n.get("smtp.port.tooltip"));
        startedProperty.setValue(MailServer.getInstance().isSMTPStarted());
        portField.setText(Integer.toString(MailServer.getInstance().getSmtpPort()));

        CheckBox redirectToSender = new CheckBox();
        redirectToSender.setTooltip(new Tooltip(I18n.get("smtp.redirect.tooltip")));
        redirectToSender.setSelected(MailServer.getInstance().isRedirectToSender());
        redirectToSender.selectedProperty().addListener((_, _, newValue) ->
            MailServer.getInstance().setRedirectToSender(newValue));

        Label redirectToSenderTitle = new Label(I18n.get("smtp.redirect.title"));
        redirectToSenderTitle.setLabelFor(redirectToSender);
        redirectToSenderTitle.setMinWidth(Region.USE_PREF_SIZE);
        redirectToSenderTitle.setTooltip(redirectToSender.getTooltip());

        titlePane.getChildren().add(1, redirectToSenderTitle);
        titlePane.getChildren().add(2, redirectToSender);
    }

    /**
     * Starts the server.
     *
     * @param port TCP port to listen to
     */
    @Override
    protected void startServer(int port) throws Exception {
        MailServer.getInstance().startSMTP(port);
    }

    /**
     * Stops the server.
     */
    @Override
    protected void stopServer() {
        MailServer.getInstance().stopSMTP();
    }

    /**
     * Handles session creation and closure.
     *
     * @param event the event
     */
    @Subscribe
    public void onSessionEvent(SMTPSessionEvent event) {
        if (event.type == SessionEvent.Type.CREATED) {
            onSessionCreated(event.sessionId);
        } else {
            onSessionClosed(event.sessionId);
        }
    }

    /**
     * Handles session log messages.
     *
     * @param event the event
     */
    @Subscribe
    public void onSessionLogEvent(SMTPSessionLogEvent event) {
        onSessionMessage(event);
    }
}
