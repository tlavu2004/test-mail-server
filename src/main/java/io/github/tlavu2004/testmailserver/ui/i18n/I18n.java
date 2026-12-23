package io.github.tlavu2004.testmailserver.ui.i18n;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;

import org.slf4j.LoggerFactory;

/** Shared desktop and console messages, with English as the root bundle. */
public final class I18n {

    private static final ResourceBundle.Control CONTROL =
        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private static Locale locale = Locale.getDefault();

    private I18n() {
    }

    /**
     * Selects the language without changing the JVM default.
     *
     * @param language supported language code or null to use the JVM locale
     */
    public static void selectLanguage(String language) {
        if (language == null) {
            locale = Locale.getDefault();
            return;
        }
        locale = switch (language.toLowerCase(Locale.ROOT)) {
            case "en", "vi", "ru" -> Locale.forLanguageTag(language);
            default -> throw new IllegalArgumentException(I18n.get("cli.badLanguage"));
        };
    }

    private static Path preference() {
        return Path.of(System.getProperty("user.home"), ".config", "test-mail-server", "language");
    }

    /** Loads the saved language, falling back to the JVM locale if unavailable. */
    public static void loadPreference() {
        selectLanguage(null);
        try {
            if (Files.isRegularFile(preference())) {
                selectLanguage(Files.readString(preference()).strip());
            }
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            LoggerFactory.getLogger(I18n.class).warn("Ignoring unavailable language preference", ex);
        }
    }

    public static void rememberLanguage() throws IOException {
        Path file = preference();
        Files.createDirectories(file.getParent());
        Files.writeString(file, language());
    }

    static Locale locale() {
        return locale;
    }

    public static String language() {
        return switch (locale.getLanguage()) {
            case "vi", "ru" -> locale.getLanguage();
            default -> "en";
        };
    }

    public static String get(String key) {
        return get(key, locale);
    }

    static String get(String key, Locale locale) {
        return ResourceBundle.getBundle("i18n.messages", locale, CONTROL).getString(key);
    }
}
