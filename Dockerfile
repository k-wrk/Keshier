FROM node:22-alpine AS dashboard-build
WORKDIR /dashboard

COPY dashboard/package.json dashboard/package-lock.json* ./
RUN npm ci
COPY dashboard ./
RUN npm run build

FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /app

COPY gradle gradle
COPY gradlew build.gradle.kts settings.gradle.kts ./
RUN ./gradlew dependencies --no-daemon

COPY src src
COPY --from=dashboard-build /dashboard/dist src/main/resources/static/admin
RUN ./gradlew bootJar --no-daemon

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

RUN addgroup -S keshier && adduser -S keshier -G keshier
USER keshier

COPY --from=build /app/build/libs/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
