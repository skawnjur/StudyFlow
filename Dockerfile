# Stage 1: Build the Spring Boot JAR using Java 27 JDK
FROM eclipse-temurin:27-jdk AS build
WORKDIR /app

# Copy Maven wrapper & pom.xml first to leverage Docker layer caching
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw dependency:go-offline -B

# Copy backend source and build the production JAR
COPY src src
RUN ./mvnw clean package -DskipTests -B

# Stage 2: Lightweight Java 27 JRE runtime image running as non-root user
FROM eclipse-temurin:27-jre
WORKDIR /app

RUN groupadd --system studyflow && useradd --system --gid studyflow --no-create-home studyflow

COPY --from=build --chown=studyflow:studyflow /app/target/*.jar app.jar

USER studyflow

EXPOSE 8080

# Cap JVM heap to 75% of container RAM so free-tier hosts (e.g. 512MB Render) never OOM
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
