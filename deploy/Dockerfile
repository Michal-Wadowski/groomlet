# Runtime image only: the jar is built on redmi-node (./mvnw package) and copied in by deploy-minipc.sh,
# so minipc never compiles. Java 25 matches the project's release level.
FROM eclipse-temurin:25-jre

WORKDIR /app
COPY groomlet.jar /app/groomlet.jar

EXPOSE 8080
# The largest work is decoding a few photos at a time for fingerprints; 256 MB is plenty
ENTRYPOINT ["java", "-Xmx256m", "-XX:+UseSerialGC", "-Djava.awt.headless=true", "-jar", "/app/groomlet.jar"]
