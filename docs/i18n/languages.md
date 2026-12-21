# Desktop languages

## Select a language

The JavaFX UI uses the JVM locale at startup. English is the fallback. Vietnamese and Russian are available.
To select Vietnamese for one launch, add the language property before the JAR option.

```sh
java -Duser.language=vi --module-path /path/to/javafx-sdk/lib --add-modules javafx.controls --enable-native-access=javafx.graphics -jar target/test-mail-server-2.0.0-SNAPSHOT.jar
```

Use `-Duser.language=ru` for Russian or `-Duser.language=en` for English.
This setting leaves protocol responses and mail content unchanged.

## How lookup works

All panes call [I18n.get](../../src/main/java/io/github/tlavu2004/testmailserver/ui/I18n.java)
with a feature key such as `smtp.redirect.title`. The three UTF-8 files live in
[src/main/resources/i18n](../../src/main/resources/i18n).

| Language | File |
| --- | --- |
| English (root) | `messages.properties` |
| Vietnamese | `messages_vi.properties` |
| Russian | `messages_ru.properties` |

For `vi-VN`, Java tries the region, then Vietnamese, then the English root.
An unsupported language uses English. A key missing from the entire chain
raises `MissingResourceException`, which makes misspellings visible.

Use `server.*` for shared server controls and `smtp.*` or `pop3.*` for protocol-specific
labels. For example, `smtp.tab` is the short tab label and `smtp.title` is the pane heading.
Renaming a pane class leaves its translation keys unchanged.

## Add a translation

1. Copy `messages.properties` to `messages_<language>.properties`, for example `messages_fr.properties`.
2. Translate the values in UTF-8. Keep every key and avoid blank values.
3. Add the suffix to [I18nTest](../../src/test/java/io/github/tlavu2004/testmailserver/ui/I18nTest.java)
   and check a representative label with a regional locale such as `fr-FR`.
4. Run `./mvnw clean verify` or `.\mvnw.cmd clean verify` on Windows.
   The coverage test reads files directly so inherited English values cannot hide missing translations.
5. Launch the rebuilt JAR with `-Duser.language=fr` and check tabs, labels and tooltips.
