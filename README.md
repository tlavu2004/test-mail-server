# test-mail-server

A Java SMTP and POP3 server for local testing, maintained by [Truong Le Anh Vu](https://github.com/tlavu2004). The listeners bind to all interfaces. Use an isolated test environment and synthetic mail.

Architecture guide · [English](docs/architecture/architecture.md) · [Tiếng Việt](docs/architecture/architecture.vi.md)

[Server roadmap](docs/roadmap/server.md)

[Desktop and CLI languages](docs/i18n/languages.md)

[Distribution builds](docs/distribution/distribution.md) · [CI and release checks](docs/release/releasing.md)

## Build and run

Install JDK 25 and set `JAVA_HOME` to its installation directory. Run the wrapper from the repository root. The binary wrapper verifies the bundled Wrapper JAR and the Maven 3.9.16 ZIP against separate SHA-256 digests. Java extracts the ZIP, so you do not need a system Maven installation or an external unzip utility.

### Run from source

From a desktop terminal, choose one profile. Both start SMTP on 2225 and POP3 on 3335. Maven resolves JavaFX for the GUI automatically.

| Mode | Windows PowerShell or cmd | Git Bash, Linux or macOS |
| --- | --- | --- |
| Desktop | `.\mvnw.cmd -Pgui` | `./mvnw -Pgui` |
| Console | `.\mvnw.cmd -Pconsole` | `./mvnw -Pconsole` |

See [Running from source](docs/development/running.md) for ports, language, mail storage, IDE setup and troubleshooting.

### Build and run the packaged JAR

On Windows (PowerShell or Command Prompt):

```powershell
.\mvnw.cmd clean verify
```

On Linux or macOS:

```sh
./mvnw clean verify
```

Start the console server on any platform using these example ports.

```sh
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar -c -s 2225 -p 3335 -m data/mailbox
```

Connect to SMTP at `127.0.0.1:2225` and POP3 at `127.0.0.1:3335`. Stop with Ctrl+C. Console mode requires at least one port and runs without JavaFX.

The Maven `verify` phase runs `PackagedProtocolIT` after packaging. This Java test launches the console JAR on temporary ports with an isolated mailbox. It checks that SMTP and POP3 accept mixed-case commands while preserving the mailbox name, subject and body. Running `mvn test` alone skips this check.

For desktop mode, omit `-c`. The JAR does not bundle JavaFX. Set the module path to the JavaFX SDK's `lib` directory (tested with OpenJFX 25.0.5 on Windows).

```sh
java --module-path /path/to/javafx-sdk/lib --add-modules javafx.controls --enable-native-access=javafx.graphics -jar target/test-mail-server-2.0.0-SNAPSHOT.jar
```

Choose **Language → Tiếng Việt** in the desktop window to switch immediately. The app saves menu choices for future launches, including command-line help. To save the same preference from the CLI, run the JAR with `--set-language vi`. Use `--language vi` or `-l vi` to override the saved language for one launch.

```sh
java -jar target/test-mail-server-2.0.0-SNAPSHOT.jar --help --language vi
```

Language selection follows the CLI option, saved preference, JVM locale and English fallback, in that order. The [language guide](docs/i18n/languages.md) covers preference storage, translation checks and the deferred RTL and pluralization work. SMTP and POP3 replies and message contents are independent of the UI language.

## Project layout

Java sources live under `src/main/java/io/github/tlavu2004/testmailserver/`.

| Path | Purpose |
| --- | --- |
| `MailServer.java` | Command-line entry point and server lifecycle |
| `cli/` | Localized console output |
| `network/` | Netty event loop threads |
| `protocol/smtp/`, `protocol/pop3/` | Protocol handlers |
| `storage/` | File-backed mailboxes |
| `event/core/` | Shared event interface and listener isolation |
| `event/` | Mailbox, session, SMTP and POP3 events |
| `ui/application/`, `ui/pane/`, `ui/event/` | JavaFX startup, tabs and UI event delivery |
| `ui/i18n/` | Shared message lookup and JavaFX language bindings |

`src/main/resources/` contains icons, styles and UTF-8 message bundles under `i18n/`. The packaged application logs to stdout at INFO via `logback.xml`.

Server tests are grouped under `server/` and packaged/launch integration tests under `integration/` in the test source tree. Maven tests use `src/test/resources/logback-test.xml` at WARN. The test configuration is excluded from the application JAR.

## Changes in 2.0.0-SNAPSHOT

- Both modes require Java 25. Maven provides JavaFX 25 at compile time. Desktop users need a matching JavaFX 25 SDK for their platform.
- Netty 4.2 handles network I/O. Integration tests use JUnit Jupiter 6 and Jakarta Mail.
- Server startup waits for the socket to bind and reports port conflicts immediately.
- Tests use temporary mailboxes and dynamically allocated ports.
- The Maven group is now io.github.tlavu2004. Java callers must update imports. The main class is io.github.tlavu2004.testmailserver.MailServer. Existing CLI flags are preserved. The desktop and CLI accept `-l` or `--language`.

## Command-line arguments

Argument                              | Description
--------------------------------------|------------
-h, --help                            | Show help
-l, --language **&lt;code&gt;**        | Language for menus, help and argument errors (`en`, `vi`, `ru`). Overrides the saved choice for one run.
--set-language **&lt;code&gt;**       | Save the default language for GUI and CLI and exit. Use this option alone.
-s, --smtp-port **&lt;port&gt;**      | Start the SMTP server on the given port
-sr, --smtp-redirect                  | Redirect all incoming messages to the sender's mailbox
-p, --pop3-port **&lt;port&gt;**      | Start the POP3 server on the given port
-m, --mail-dir **&lt;directory&gt;**  | Path to directory to store user's mailboxes and mail messages
-c, --console                         | Start the application in the console mode. No GUI. Can be used to start the application as a *nix daemon or a Windows Service

### SMTP server tab

![SMTP Server](docs/images/smtp-server.png)

Shows a list of SMTP transactions and its details.

### POP3 server tab

![POP3 Server](docs/images/pop3-server.png)

Shows a list of POP3 transactions and its details.

### Mailboxes tab

![Mailboxes](docs/images/mailboxes.png)

Shows a list of user's mailboxes, messages in mailboxes and message's bodies.

## License

[Original work](https://github.com/eugenehr/test-mail-server) copyright 2018–2020 Eugene Khrustalev. Fork modifications copyright 2024 Truong Le Anh Vu. This fork retains the [Apache License, Version 2.0](LICENSE).

## Test coverage

Run `./mvnw -B clean verify` (or `.\mvnw.cmd -B clean verify` in PowerShell). Open `target/site/jacoco/index.html` for the coverage report or use `target/site/jacoco/jacoco.xml` for automation. The report combines application coverage from the Maven test JVM and the JVMs started by the packaged JAR tests. The separate Maven launch profile smoke checks are outside this report. Coverage is report-only while the baseline is reviewed.
