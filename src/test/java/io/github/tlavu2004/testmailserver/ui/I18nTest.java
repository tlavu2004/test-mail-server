package io.github.tlavu2004.testmailserver.ui;

import java.io.IOException;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.PropertyResourceBundle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class I18nTest {

    private static PropertyResourceBundle readBundle(String suffix) throws IOException {
        String path = "/i18n/messages" + suffix + ".properties";
        try (var stream = I18nTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new PropertyResourceBundle(stream);
        }
    }

    @Test
    void translationsAreCompleteWithoutInheritedKeys() throws IOException {
        var english = readBundle("");
        assertFalse(english.keySet().isEmpty());
        for (String suffix : new String[]{"", "_vi", "_ru"}) {
            var bundle = suffix.isEmpty() ? english : readBundle(suffix);
            assertEquals(english.keySet(), bundle.keySet(), suffix);
            bundle.keySet().forEach(key -> assertFalse(bundle.getString(key).isBlank(), suffix + " " + key));
        }
    }

    @Test
    void regionalLocalesSelectTheirLanguage() {
        assertEquals("Mailboxes", I18n.get("mailboxes.title", Locale.US));
        assertEquals("Hộp thư", I18n.get("mailboxes.title", Locale.forLanguageTag("vi-VN")));
        assertEquals("Почтовые ящики", I18n.get("mailboxes.title", Locale.forLanguageTag("ru-RU")));
    }

    @Test
    void unsupportedLocaleUsesEnglishAndUnknownKeysFail() {
        assertEquals("Test Mail Server", I18n.get("app.title", Locale.forLanguageTag("zz-ZZ")));
        assertThrows(MissingResourceException.class, () -> I18n.get("unknown.key"));
    }

    @Test
    void explicitLanguageOverridesOnlyDesktopMessages() {
        Locale original = Locale.getDefault();
        try {
            I18n.selectLanguage("VI");
            assertEquals("Đóng", I18n.get("server.error.close"));
            I18n.selectLanguage("ru");
            assertEquals("Закрыть", I18n.get("server.error.close"));
            I18n.selectLanguage("en");
            assertEquals("Close", I18n.get("server.error.close"));
            assertThrows(IllegalArgumentException.class, () -> I18n.selectLanguage("zz"));
            assertEquals(original, Locale.getDefault());
        } finally {
            I18n.selectLanguage(null);
        }
        assertEquals(I18n.get("app.title", original), I18n.get("app.title"));
    }
}
