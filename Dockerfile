# ---- 1. Build: has Maven and the whole JDK, and is thrown away afterwards ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# Libraries first. Docker remembers this step, so they are only downloaded again when pom.xml changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Our code changes all the time, so it comes last.
COPY src src
RUN mvn -B -q package -DskipTests

# ---- 2. Run: only Java and our jar ----
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system zombie
USER zombie
COPY --from=build /app/target/outbreak-engine-*.jar app.jar

# application.properties only lets this computer in. Inside a container that would be nobody.
ENV SERVER_ADDRESS=0.0.0.0
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
