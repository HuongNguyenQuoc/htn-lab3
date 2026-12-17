# Stage 1: Build Spring Boot fat JAR with Java 25
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B dependency:resolve -DincludeScope=runtime

COPY src src
RUN ./mvnw -B package -DskipTests && mv target/*.jar target/app.jar

# Stage 2: Minimal JRE 25 runtime
FROM eclipse-temurin:25-jre
WORKDIR /app

RUN useradd --system --create-home appuser
COPY --from=builder /app/target/app.jar app.jar
RUN chown appuser:appuser app.jar
USER appuser

ENV PORT=8080
EXPOSE 8080

ENTRYPOINT ["java", "-Djava.security.egd=file:/dev/./urandom", "-jar", "/app/app.jar"]
