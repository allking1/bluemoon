# syntax=docker/dockerfile:1
# CHỈ DÙNG CHO DEV: build và chạy backend BlueMoon trong container để phát triển frontend.
# Không phải image triển khai (triển khai thuộc BM-020). Build context là gốc repo.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 \
    chmod +x mvnw && ./mvnw -q -B -DskipTests package && cp target/*.jar /app.jar

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
