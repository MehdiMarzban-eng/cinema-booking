FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main src/main
RUN mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/cinema.jar cinema.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "cinema.jar"]
