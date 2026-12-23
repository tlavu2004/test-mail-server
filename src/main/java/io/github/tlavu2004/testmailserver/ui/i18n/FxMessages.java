package io.github.tlavu2004.testmailserver.ui.i18n;

import java.util.Locale;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;

/** Keeps JavaFX dependencies out of console message lookup. */
public final class FxMessages {
    private static final ObjectProperty<Locale> LANGUAGE = new SimpleObjectProperty<>(I18n.locale());

    private FxMessages() {
    }

    public static void select(String language) {
        I18n.selectLanguage(language);
        LANGUAGE.set(I18n.locale());
    }

    public static StringBinding text(String key) {
        return Bindings.createStringBinding(() -> I18n.get(key, LANGUAGE.get()), LANGUAGE);
    }

    public static Label label(String key) {
        var label = new Label();
        label.textProperty().bind(text(key));
        return label;
    }

    public static Tooltip tooltip(String key) {
        var tooltip = new Tooltip();
        tooltip.textProperty().bind(text(key));
        return tooltip;
    }
}
