package io.github.tlavu2004.testmailserver.ui;

import java.util.Locale;
import java.util.ResourceBundle;

/** Shared JavaFX messages, with English as the root bundle. */
public final class I18n {

    private static final ResourceBundle.Control CONTROL =
        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private static Locale desktopLocale = Locale.getDefault();

    private I18n() {
    }

    /**
     * Selects the desktop language before creating JavaFX controls.
     *
     * @param language supported language code or null to use the JVM locale
     */
    public static void selectLanguage(String language) {
        if (language == null) {
            desktopLocale = Locale.getDefault();
            return;
        }
        desktopLocale = switch (language.toLowerCase(Locale.ROOT)) {
            case "en", "vi", "ru" -> Locale.forLanguageTag(language);
            default -> throw new IllegalArgumentException("Unsupported language. Choose en, vi or ru.");
        };
    }

    public static String get(String key) {
        return get(key, desktopLocale);
    }

    static String get(String key, Locale locale) {
        return ResourceBundle.getBundle("i18n.messages", locale, CONTROL).getString(key);
    }
}
