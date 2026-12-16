FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main ./src/main
RUN mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# Исправления пакетов Alpine, которые ещё не вошли в базовый образ.
RUN apk upgrade --no-cache
RUN addgroup -S -g 10001 intake \
    && adduser -S -D -H -u 10001 -G intake intake \
    && mkdir -p /app/data/attachments \
    && chown -R intake:intake /app/data
COPY --from=build /build/target/*.jar /app/intake.jar
USER intake
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/intake.jar"]
