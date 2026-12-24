# Distribution builds

[README](../../README.md) · [CI and release checks](../release/releasing.md)

Run these commands from the repository root using JDK 25. Use only synthetic mail on isolated test networks. Both listeners bind to all interfaces in their environment.

## Docker console

Build the executable JAR and Docker image first. Start Docker Desktop or another compatible Docker engine before building the image.

### Git Bash, Linux or macOS

```bash
./mvnw clean verify
docker build -t test-mail-server:local .
MSYS_NO_PATHCONV=1 docker run --rm -p 127.0.0.1:2225:2225 -p 127.0.0.1:3335:3335 -v test-mail-data:/mail test-mail-server:local
```

On Windows, the `MSYS_NO_PATHCONV=1` setting prevents Git Bash from converting the container path `/mail` into a Windows path.

### PowerShell

```powershell
.\mvnw.cmd clean verify
docker build -t test-mail-server:local .
docker run --rm -p 127.0.0.1:2225:2225 -p 127.0.0.1:3335:3335 -v test-mail-data:/mail test-mail-server:local
```

The image runs as UID and GID 10001 on a Java 25 runtime. Connect to localhost on SMTP port 2225 or POP3 port 3335. The named volume preserves mail between runs. Omit `-v test-mail-data:/mail` for disposable storage. For different client ports, change only the host side of each mapping. To override the server defaults, supply all options after the image name, including both ports and the mail directory. The entry point always selects console mode.

## Windows x64 desktop

Set `JAVA_HOME` to a Windows x64 JDK 25 installation that includes `jpackage`. Use the common desktop build entry point from Git Bash. It dispatches to the Windows PowerShell packager. Desktop packaging currently supports Windows x64.

### Git Bash

```bash
./packaging/build.sh
```

### PowerShell

```powershell
.\packaging\windows\build.ps1
```

The script runs a clean Maven build and packages the tested JAR, JavaFX modules and a Java runtime into `target/test-mail-server-<version>-windows-x64.zip`. Save previous artifacts outside `target` before running it. No WiX installation is needed for this portable application image.

Extract the entire ZIP to a writable folder. Open `TestMailServer.exe` to launch the desktop interface. Keep `app` and `runtime` next to the executable. A system JDK and separate JavaFX SDK are unnecessary on the destination PC. By default the app stores mail under `.test-mail-server` relative to its working directory. To keep mail outside the installation, open a terminal in the extracted `TestMailServer` folder and pass an explicit path.

### Extract and launch

Choose one shell below and run its commands from the repository root. Replace the ZIP filename if your build uses a different version. Use a fresh extraction directory for each review run.

#### Git Bash

```bash
unzip target/test-mail-server-2.0.0-SNAPSHOT-windows-x64.zip -d target/pr9-review
./target/pr9-review/TestMailServer/TestMailServer.exe \
  -s 2225 -p 3335 -l vi \
  -m "$PWD/target/pr9-review-mailbox"
```

You can also extract the ZIP with Explorer and run the same launch command if you extracted it to the same destination.

#### PowerShell

```powershell
Expand-Archive -LiteralPath 'target/test-mail-server-2.0.0-SNAPSHOT-windows-x64.zip' -DestinationPath 'target/pr9-review'
& .\target\pr9-review\TestMailServer\TestMailServer.exe `
  -s 2225 -p 3335 -l vi `
  -m "$PWD\target\pr9-review-mailbox"
```

### Verify desktop startup and shutdown

While the Vietnamese GUI is open, run the check for your shell. Expect both SMTP port 2225 and POP3 port 3335 to be listening. Close the window with X and run the same check again. Expect no output for either port. Close any Docker or console instance using those ports before starting the desktop check.

#### Git Bash

```bash
netstat -ano | grep -E ':(2225|3335)[[:space:]].*LISTENING'
```

#### PowerShell

```powershell
Get-NetTCPConnection -LocalPort 2225,3335 -State Listen -ErrorAction SilentlyContinue
```
