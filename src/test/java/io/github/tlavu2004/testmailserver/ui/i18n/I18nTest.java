package io.github.tlavu2004.testmailserver.ui.i18n;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.PropertyResourceBundle;
import java.util.Set;
import javax.tools.ToolProvider;

import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class I18nTest {

    private static final int EXPECTED_KEY_COUNT = 38;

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
        for (String suffix : new String[]{"", "_vi", "_ru"}) {
            var bundle = suffix.isEmpty() ? english : readBundle(suffix);
            assertEquals(EXPECTED_KEY_COUNT, bundle.keySet().size(), "messages" + suffix + ".properties");
            assertEquals(english.keySet(), bundle.keySet(), suffix);
            bundle.keySet().forEach(key -> assertFalse(bundle.getString(key).isBlank(), suffix + " " + key));
        }
    }

    @Test
    void everyProductionKeyIsDefinedAndUsed() throws IOException {
        var keys = new HashSet<String>();
        var calls = Set.of("I18n.get", "FxMessages.text", "FxMessages.label", "FxMessages.tooltip");
        var scanner = new TreeScanner<Void, Void>() {
            @Override
            public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
                if (calls.contains(call.getMethodSelect().toString())) {
                    var first = call.getArguments().getFirst();
                    if (first instanceof LiteralTree literal) {
                        keys.add((String) literal.getValue());
                    }
                }
                return super.visitMethodInvocation(call, unused);
            }
        };
        var compiler = ToolProvider.getSystemJavaCompiler();
        try (var files = Files.walk(Path.of("src/main/java"));
             var manager = compiler.getStandardFileManager(null, null, java.nio.charset.StandardCharsets.UTF_8)) {
            var sources = files.filter(path -> path.toString().endsWith(".java")).toList();
            var task = (JavacTask) compiler.getTask(null, manager, null, null, null,
                manager.getJavaFileObjectsFromPaths(sources));
            task.parse().forEach(tree -> scanner.scan(tree, null));
        }
        var defined = readBundle("").keySet();
        var unused = new HashSet<>(defined);
        unused.removeAll(keys);
        var missing = new HashSet<>(keys);
        missing.removeAll(defined);
        assertEquals(defined, keys, "Unused keys " + unused + ", missing keys " + missing);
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
    void bindingsRefreshOnEveryLanguageChange() {
        var binding = FxMessages.text("language.menu");
        try {
            FxMessages.select("vi");
            assertEquals("Ngôn ngữ", binding.get());
            FxMessages.select("ru");
            assertEquals("Язык", binding.get());
            FxMessages.select("en");
            assertEquals("Language", binding.get());
        } finally {
            binding.dispose();
            FxMessages.select(null);
        }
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
