FROM maven:3.9.12-eclipse-temurin-21 AS build
WORKDIR /source
COPY pom.xml ./
COPY src src
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /source/target/turnos-api-*.jar /app/turnos.jar
USER 10001
ENV TURNOS_BIND_ADDRESS=0.0.0.0
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/turnos.jar"]
