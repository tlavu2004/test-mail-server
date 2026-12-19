# Distribution builds

Run these commands from the repository root on JDK 25. Use only synthetic
mail on isolated test networks. Both listeners bind to all interfaces in
their environment.

## Docker console

Build the executable JAR first. On Windows substitute .\mvnw.cmd for ./mvnw.

~~~sh
./mvnw clean verify
docker build -t test-mail-server:local .
docker run --rm -p 127.0.0.1:2225:2225 -p 127.0.0.1:3335:3335 -v test-mail-data:/mail test-mail-server:local
~~~

The image runs as UID and GID 10001 on a Java 25 runtime. Connect to
localhost on SMTP 2225 or POP3 3335. The named volume preserves mail between
runs. Omit the volume for disposable storage. For different client ports,
change only the host side of each mapping. To override the server defaults,
supply all options after the image name, including both ports and the mail
directory. The entry point always selects console mode.

## Windows x64 desktop

Set JAVA_HOME to a Windows x64 JDK 25 with jpackage. Run in PowerShell:

~~~powershell
.\packaging\windows\build.ps1
~~~

The script runs a clean Maven build and packages the tested JAR, JavaFX
modules and a Java runtime into target/test-mail-server-<version>-windows-x64.zip.
Save previous artifacts outside target before running it. No WiX installation
is needed for this portable application image.

Extract the entire ZIP to a writable folder. Open TestMailServer.exe to
launch the desktop interface. Keep app and runtime next to the executable.
A system JDK and separate JavaFX SDK are unnecessary on the destination PC.
By default the app stores mail under .test-mail-server relative to its working
directory. To keep mail outside the installation, pass an explicit path:

~~~powershell
.\TestMailServer.exe --mail-dir "$HOME\TestMailServerMail"
~~~
