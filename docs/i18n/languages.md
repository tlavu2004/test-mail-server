# Desktop and CLI languages

## Switch languages while the server is running

Open **Language** (Vietnamese **Ngôn ngữ**, Russian **Язык**) and select
**English**, **Tiếng Việt** or **Русский**. JavaFX updates the window title,
tabs, labels and tooltips in place. The selected tab, ports, mailbox and
connections stay active.

The menu saves the language code in `.config/test-mail-server/language` under
the Java user home, for example `%USERPROFILE%\.config\test-mail-server\language`
on Windows. Delete that file to restore automatic selection on the next launch.
An unreadable or invalid preference falls back to the JVM locale. If saving
fails, the menu choice still applies to the current window.

## Save a default from the CLI

Run `--set-language` on its own to write the same preference as the desktop
menu. The command exits without launching JavaFX or opening server ports.
A running window picks up the saved choice on its next launch.

```sh
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar --set-language ru
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar --help
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar --help -l vi
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar --help
```

The three help screens appear in Russian, Vietnamese and Russian. Run
`--set-language vi` to make Vietnamese the default again. A write failure
exits with status 1. An invalid language leaves the saved choice intact.

## Override the language for one launch

1. An explicit `-l` or `--language` option wins for this launch.
2. Otherwise the desktop and CLI read the last saved choice.
3. With no saved choice they use the JVM locale.
4. Unsupported JVM locales use English.

Both language options accept `en`, `vi` or `ru` regardless of case. An invalid
explicit code reports an error in the saved or default language and exits
with status 2 before opening ports.

```sh
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar --help --language vi
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar -l ru -c -s 2225 -p 3335
java --module-path /path/to/javafx-sdk/lib --add-modules javafx.controls --enable-native-access=javafx.graphics -jar target/test-mail-server-2.0.0-SNAPSHOT.jar -l vi
```

The executable JAR writes help and argument errors directly to the Windows
console using Unicode, leaving the terminal code page unchanged. Files and
pipes receive UTF-8. The JAR manifest enables native access for unnamed modules
so the JDK can call WriteConsoleW. For a classpath launch without native access,
use a UTF-8 terminal. In Git Bash on Windows you can also pipe help through
`cat` to let Bash handle UTF-8 output.

The first command prints Vietnamese help without JavaFX. To try a localized
validation error, run the same command with `-s invalid` in place of `--help`.
The second command starts a console server. Technical logs remain in English.
The third launches the desktop in Vietnamese.

## Internationalization and localization

**Internationalization (i18n)** provides shared keys, locale selection and
fallback.
[I18n](../../src/main/java/io/github/tlavu2004/testmailserver/ui/i18n/I18n.java)
works without JavaFX.
[FxMessages](../../src/main/java/io/github/tlavu2004/testmailserver/ui/i18n/FxMessages.java)
binds desktop text to an observable locale. The JVM locale stays unchanged.

**Localization (l10n)** supplies the wording for labels, tooltips, dialogs,
help and argument errors. SMTP and POP3 replies, mail contents, ports and
identifiers stay independent of language.

**Deferred scope.** Right-to-left (RTL) layout and locale-specific pluralization
are not implemented in PR #7. All three current languages use left-to-right
layout. The current messages do not require count-dependent grammatical forms.

## Translation files

The three UTF-8 bundles live in [src/main/resources/i18n](../../src/main/resources/i18n).

| Language | File |
| --- | --- |
| English (root) | `messages.properties` |
| Vietnamese | `messages_vi.properties` |
| Russian | `messages_ru.properties` |

For `vi-VN`, Java tries the region, then Vietnamese, then the English root.
An unsupported JVM locale uses English. A key missing from the entire chain
raises `MissingResourceException`, which makes misspellings visible.

Use `server.*` for shared server controls and `smtp.*` or `pop3.*` for
protocol-specific labels. For example, `smtp.tab` is the short tab label and
`smtp.title` is the pane heading. Renaming a pane class leaves its translation
keys unchanged.

## Add a translation

1. Copy `messages.properties` to `messages_<language>.properties`, for example `messages_fr.properties`.
2. Translate the values in UTF-8. Keep every key and avoid blank values.
3. Update `I18n.selectLanguage`, `I18n.language`, the menu in `Application`, CLI help and documentation.
4. Add the suffix to [I18nTest](../../src/test/java/io/github/tlavu2004/testmailserver/ui/i18n/I18nTest.java)
   and check a representative label with a regional locale such as `fr-FR`.
5. Run `./mvnw clean verify` or `.\mvnw.cmd clean verify` on Windows.
   The coverage test reads files directly so inherited English values cannot hide missing translations.
6. Launch the rebuilt JAR with `--language fr` and check tabs, labels and tooltips.

## Detect unused and missing keys

During `mvnw test`, `I18nTest` parses production Java source with the JDK
compiler and compares literal keys in `I18n.get`, `FxMessages.text`,
`FxMessages.label` and `FxMessages.tooltip` against the English bundle.
Missing and unused keys fail the build. Calls inside comments and test code
do not count. Keep keys as string literals at the call site. If you add another
lookup helper, register it in the scanner as well. A separate test checks the
other bundles directly for missing, extra or blank entries.
