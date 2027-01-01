# Takes the folder of jars made by `./gradlew :server:installDesktopDist`. Without a RUN step the other architecture needs no emulation.
FROM eclipse-temurin:21-jre

COPY build/install/vibits-server-desktop/lib /app/lib

ARG VERSION=dev
ENV SERVER_VERSION=$VERSION

USER 1000:1000
ENTRYPOINT ["java", "-cp", "/app/lib/*", "space.be1ski.vibits.server.MainKt"]
CMD ["/config/config.json"]
