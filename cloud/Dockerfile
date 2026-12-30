# syntax=docker/dockerfile:1
FROM node:22-bookworm-slim AS ui
WORKDIR /ui
COPY frontend/package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY cloud/settings.xml settings.xml
COPY src/main/ src/main/
COPY --from=ui /ui/dist/ src/main/resources/static/
RUN --mount=type=cache,id=reconflow-cloud-google-central,target=/root/.m2/repository \
    mvn -s settings.xml -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /build/target/*-api.jar app.jar
USER 10001:10001
EXPOSE 10000
ENTRYPOINT ["java","-Xms48m","-Xmx224m","-Xss512k","-XX:+UseSerialGC","-XX:ActiveProcessorCount=1","-XX:TieredStopAtLevel=1","-XX:+ExitOnOutOfMemoryError","-jar","app.jar","--spring.profiles.active=cloud"]
