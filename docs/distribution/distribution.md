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

Set `JAVA_HOME` to a Windows x64 JDK 25 installation that includes `jpackage`. The Windows packaging script uses PowerShell for native Windows tooling and can be invoked directly from either shell.

### Git Bash

```bash
powershell.exe -NoProfile -File ./packaging/windows/build.ps1
```

### PowerShell

```powershell
.\packaging\windows\build.ps1
```

The script runs a clean Maven build and packages the tested JAR, JavaFX modules and a Java runtime into `target/test-mail-server-<version>-windows-x64.zip`. Save previous artifacts outside `target` before running it. No WiX installation is needed for this portable application image.

Extract the entire ZIP to a writable folder. Open `TestMailServer.exe` to launch the desktop interface. Keep `app` and `runtime` next to the executable. A system JDK and separate JavaFX SDK are unnecessary on the destination PC. By default the app stores mail under `.test-mail-server` relative to its working directory. To keep mail outside the installation, open a terminal in the extracted `TestMailServer` folder and pass an explicit path.

### Launch from Git Bash

```bash
./TestMailServer.exe --mail-dir "$HOME/TestMailServerMail"
```

### Launch from PowerShell

```powershell
.\TestMailServer.exe --mail-dir "$HOME\TestMailServerMail"
```
