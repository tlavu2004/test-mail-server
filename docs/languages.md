# Desktop languages

The JavaFX UI uses the JVM locale. English is the fallback. Vietnamese and Russian are available.
To select Vietnamese for one launch, add the language property before the JAR option.

```sh
java -Duser.language=vi --module-path /path/to/javafx-sdk/lib --add-modules javafx.controls --enable-native-access=javafx.graphics -jar target/test-mail-server-2.0.0-SNAPSHOT.jar
```

Use `-Duser.language=ru` for Russian or `-Duser.language=en` for English.
This setting leaves protocol responses and mail content unchanged.
