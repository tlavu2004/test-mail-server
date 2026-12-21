# Desktop languages

## Select a language

Choose English (`en`), Vietnamese (`vi`) or Russian (`ru`) when launching the desktop.
Place the application option after the JAR name.

```sh
java --module-path /path/to/javafx-sdk/lib --add-modules javafx.controls --enable-native-access=javafx.graphics -jar target/test-mail-server-2.0.0-SNAPSHOT.jar --language vi
```

The short form `-l vi` works too. Restart the application to change the display language.

| JVM option before `-jar` | Application option after the JAR | Desktop result |
| --- | --- | --- |
| `-Duser.language=ru` | `--language vi` | Vietnamese |
| `-Duser.language=vi` | `-l en` | English |
| `-Duser.language=ru` | omitted | Russian |
| `-Duser.language=zz` | omitted | English fallback |

Codes are case-insensitive. An unsupported explicit code such as `--language zz`
reports an error and stops startup before opening ports. With no explicit option,
the JVM locale determines which bundle to load. The choice applies only to desktop
messages and leaves the JVM default locale unchanged.

## Internationalization and localization

**Internationalization (i18n)** provides shared keys, locale selection and fallback.
**Localization (l10n)** supplies the wording for each language, including labels,
tooltips and the startup error dialog. The dialog suggests checking the port and
logs. Technical exception details stay in the log.

Console mode accepts the same language option without loading a JavaFX window.
CLI help and technical logs remain in English. The language setting does not
translate SMTP or POP3 replies, message contents, ports or identifiers.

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
3. Register the language code in `I18n.selectLanguage` and update CLI help and documentation.
4. Add the suffix to [I18nTest](../../src/test/java/io/github/tlavu2004/testmailserver/ui/I18nTest.java)
   and check a representative label with a regional locale such as `fr-FR`.
5. Run `./mvnw clean verify` or `.\mvnw.cmd clean verify` on Windows.
   The coverage test reads files directly so inherited English values cannot hide missing translations.
6. Launch the rebuilt JAR with `--language fr` and check tabs, labels and tooltips.
