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

import io.github.tlavu2004.testmailserver.MailServer;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionEvent;
import io.github.tlavu2004.testmailserver.event.pop3.POP3SessionLogEvent;
import io.github.tlavu2004.testmailserver.event.session.SessionEvent;
import io.github.tlavu2004.testmailserver.ui.i18n.FxMessages;

/**
 * POP3 server pane.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public final class POP3Pane extends ServerPane {

    /**
     * Creates a POP3 server pane.
     */
    public POP3Pane() {
        super(FxMessages.label("pop3.title"), FxMessages.tooltip("pop3.port.tooltip"));
        startedProperty.setValue(MailServer.getInstance().isPOP3Started());
        portField.setText(Integer.toString(MailServer.getInstance().getPop3Port()));
    }

    /**
     * Starts the server.
     *
     * @param port TCP port to listen to
     */
    @Override
    protected void startServer(int port) throws Exception {
        MailServer.getInstance().startPOP3(port);
    }

    /**
     * Stops the server.
     */
    @Override
    protected void stopServer() {
        MailServer.getInstance().stopPOP3();
    }

    /**
     * Handles session creation and closure.
     *
     * @param event the event
     */
    @Subscribe
    public void onSessionEvent(POP3SessionEvent event) {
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
    public void onSessionLogEvent(POP3SessionLogEvent event) {
        onSessionMessage(event);
    }
}
