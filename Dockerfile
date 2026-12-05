# Build the jar first: ./gradlew bootJar
FROM eclipse-temurin:21-jre
COPY build/libs/caddy-custom-domains-0.0.1-SNAPSHOT.jar /app.jar
ENTRYPOINT ["java", "-jar", "/app.jar"]
