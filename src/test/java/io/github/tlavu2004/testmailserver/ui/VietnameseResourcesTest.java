package io.github.tlavu2004.testmailserver.ui;

import java.util.Locale;
import java.util.ResourceBundle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class VietnameseResourcesTest {
    @Test
    void everyLabelHasAVietnameseTranslation() {
        var control = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);
        for (String pane : new String[]{"application.Application", "pane.MailboxesPane",
                "pane.POP3Pane", "pane.SMTPPane", "pane.ServerPane"}) {
            String base = getClass().getPackageName() + "." + pane;
            var defaults = ResourceBundle.getBundle(base, Locale.ROOT, control);
            var translation = ResourceBundle.getBundle(base + "_vi", Locale.ROOT, control);
            assertEquals(defaults.keySet(), translation.keySet(), base);
            translation.keySet().forEach(key -> assertFalse(translation.getString(key).isBlank(), key));
        }
        var app = ResourceBundle.getBundle(getClass().getPackageName() + ".application.Application",
            Locale.forLanguageTag("vi-VN"));
        assertEquals("Hộp thư", app.getString("mailboxes.title"));
    }
}
