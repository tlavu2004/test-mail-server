package io.github.tlavu2004.testmailserver.ui;

import java.util.Locale;
import java.util.ResourceBundle;

/** Shared JavaFX messages, with English as the root bundle. */
public final class I18n {

    private static final ResourceBundle.Control CONTROL =
        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private I18n() {
    }

    public static String get(String key) {
        return get(key, Locale.getDefault());
    }

    static String get(String key, Locale locale) {
        return ResourceBundle.getBundle("i18n.messages", locale, CONTROL).getString(key);
    }
}
