FROM eclipse-temurin:25-jre
WORKDIR /app
RUN mkdir /mail && chown 10001:10001 /mail
COPY target/test-mail-server-*.jar /app/server.jar
USER 10001:10001
EXPOSE 2225 3335
ENTRYPOINT ["java", "-jar", "/app/server.jar", "--console"]
CMD ["--smtp-port", "2225", "--pop3-port", "3335", "--mail-dir", "/mail"]
