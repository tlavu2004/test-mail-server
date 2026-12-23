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

package io.github.tlavu2004.testmailserver.ui.event;

import com.google.common.eventbus.EventBus;
import javafx.application.Platform;

import io.github.tlavu2004.testmailserver.event.core.ServerEvent;

/**
 * EventBus for UI notifications.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public class UIEventBus {

    private static final EventBus BUS = new EventBus();
    private static volatile boolean enabled;

    public static void setEnabled(boolean enabled) {
        UIEventBus.enabled = enabled;
    }

    public static void register(Object subscriber) {
        BUS.register(subscriber);
    }

    public static void post(final ServerEvent event) {
        // Post events only if UI is started
        if (enabled) {
            Platform.runLater(() -> BUS.post(event));
        }
    }
}
