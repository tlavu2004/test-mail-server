# test-mail-server

A Java SMTP and POP3 server for local testing, based on [eugenehr/test-mail-server](https://github.com/eugenehr/test-mail-server).
The listeners bind to all interfaces. Use an isolated test environment and synthetic mail.

## Build and run

Build with Maven 3.9 and JDK 21 or 25. Run from the repository root with the PostalWire ports.

```sh
mvn clean verify
java -jar target/test-mail-server-1.1.jar -c -s 2225 -p 3335 -m data/mailbox
```

Connect to SMTP at `127.0.0.1:2225` and POP3 at `127.0.0.1:3335`. Stop with Ctrl+C.
Console mode requires at least one port and runs without JavaFX.
For desktop mode, use a Java runtime with JavaFX or point to a compatible JavaFX SDK.

```sh
java --module-path /path/to/javafx-sdk/lib --add-modules javafx.controls -jar target/test-mail-server-1.1.jar
```

## Changes in 1.1

- Maven resolves JavaFX at compile time on JDK 17+. The JAR targets Java 8 bytecode.
- Server startup waits for the socket to bind and reports port conflicts immediately.
- Tests use temporary mailboxes and dynamically allocated ports.
- Java callers must update imports for `network.DaemonEventLoopGroup`, `protocol.SMTPHandler`, `protocol.POP3Handler` and `storage.Mailboxes` under `ru.eugenehr.testmailserver`. The CLI flags and main class are unchanged.

### Command-line arguments

Argument                              | Description
--------------------------------------|------------
-h, --help                            | Show help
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


### Erlang version

An [Erlang&trade;-based version](https://github.com/eugenehr/testmailsrv) is also available.

### License

This software is licensed under the [Apache License, Version 2.0](http://www.apache.org/licenses/LICENSE-2.0).