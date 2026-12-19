# syntax=docker/dockerfile:1
# Image backend BlueMoon cho deploy/docker-compose.yml. Build context là gốc repo.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 chmod +x mvnw && ./mvnw -q -B -DskipTests package && cp target/*.jar /app.jar

FROM eclipse-temurin:25-jre
# Chạy bằng user thường, không phải root.
RUN groupadd --system bluemoon && useradd --system --gid bluemoon --no-create-home bluemoon
WORKDIR /app
COPY --from=build /app.jar app.jar
USER bluemoon
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
