# syntax=docker/dockerfile:1
# Image backend BlueMoon cho demo/docker-compose.yml (tách hoàn toàn khỏi deploy/).
# Build context là gốc repo.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 chmod +x mvnw && ./mvnw -q -B -DskipTests package && cp target/*.jar /app.jar

FROM eclipse-temurin:25-jre
RUN groupadd --system bluemoon && useradd --system --gid bluemoon --no-create-home bluemoon
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
COPY demo/backend-entrypoint.sh /app/backend-entrypoint.sh
RUN chmod 0755 /app/backend-entrypoint.sh
USER bluemoon
EXPOSE 8080
ENTRYPOINT ["/app/backend-entrypoint.sh"]
