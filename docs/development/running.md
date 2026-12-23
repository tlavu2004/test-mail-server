# Running from source

[README](../../README.md) · [Language guide](../i18n/languages.md)

## Start here

Install JDK 25, set `JAVA_HOME` to the JDK directory and open a terminal in the
repository root (the directory containing `pom.xml`). The first run needs network
access to download Maven and dependencies. The GUI also needs a graphical
session and a platform supported by JavaFX 25. Maven supplies the JavaFX
modules and native libraries. Leave `FX_PATH` unset.

Use an isolated environment and synthetic mail. Both listeners bind to all
interfaces. Choose one launch command at a time when using the same ports.

| Task | PowerShell or Command Prompt | Git Bash, Linux or macOS |
| --- | --- | --- |
| Check Maven reports Java 25 | `.\mvnw.cmd -v` | `./mvnw -v` |
| Open the desktop window | `.\mvnw.cmd -Pgui` | `./mvnw -Pgui` |
| Run in the terminal | `.\mvnw.cmd -Pconsole` | `./mvnw -Pconsole` |
| Build and test without starting a persistent server | `.\mvnw.cmd clean verify` | `./mvnw clean verify` |

Each profile supplies the default Maven goals `compile exec:exec`. An explicit
goal overrides those defaults. To rebuild from scratch, run `clean verify`
first and launch the profile in a separate command.

## Configure one launch

| Maven property | Default | Effect |
| --- | --- | --- |
| `smtp.port` | `2225` | SMTP listener |
| `pop3.port` | `3335` | POP3 listener |
| `server.language` | `en` | English, Vietnamese (`vi`) or Russian (`ru`) |
| `mail.dir` | `data/mailbox` under the repository root | Persistent test mail shared by both profiles |

The profiles pass an explicit language on every launch. This takes precedence
over the saved preference without changing it. To use the saved language on
startup, run the [packaged JAR](../../README.md#build-and-run-the-packaged-jar)
without a language option. Technical logs stay in English.

Quote each complete property argument, especially in PowerShell. For example,
start a Vietnamese desktop with a separate mailbox on Windows.

```powershell
.\mvnw.cmd -Pgui "-Dserver.language=vi" "-Dsmtp.port=32225" "-Dpop3.port=33335" "-Dmail.dir=target/test mail"
```

Run a Russian console from Git Bash, Linux or macOS.

```sh
./mvnw -Pconsole -Dserver.language=ru -Dsmtp.port=32225 -Dpop3.port=33335 "-Dmail.dir=target/test mail"
```

Maven clean removes mail stored under `target`. Keep disposable test data there.

## Check and stop

1. Look for both `SMTP server started` and `POP3 server started` with the
   selected ports. The GUI displays a localized window. Console mode stays
   in the terminal.
2. Connect a test client to `127.0.0.1` using the configured ports. Send a
   message via SMTP and retrieve it via POP3 using the recipient as the user.
3. Close the desktop window for a normal exit, or press Ctrl+C once in the
   launching terminal for either profile. Git Bash may report exit code 130
   after an interrupt. Both ports should be available for the next launch.
   An idle client timeout only closes that client connection.

Both profiles tell the application JVM to exit when its Maven parent exits.
This also covers Git Bash on Windows when only Maven receives Ctrl+C.
Direct JAR launches do not enable this behavior by default.

If a port is busy, stop the previous instance or change the affected port.
For Java version errors, compare the wrapper version output with `JAVA_HOME`.
On a headless machine use the console profile.

## Use an IDE

The same commands work in an integrated terminal. Set the project's Java
runtime to JDK 25 if you also want editor support.

- **IntelliJ IDEA** — Open the root POM as a Maven project and use Terminal.
- **VS Code** — Open the repository folder and use Terminal → New Terminal.
- **Eclipse** — Import Existing Maven Projects and use a local terminal at the
  repository root.

An external terminal works with all three editors. No shared IDE run
configuration, environment file or manually installed JavaFX SDK is required
for these profiles.
