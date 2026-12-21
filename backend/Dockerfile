FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src src
RUN mvn -B -Dmaven.test.skip=true package
FROM eclipse-temurin:21-jre
COPY --from=build /app/target/hotel-1.0.0.jar /app.jar
USER 10001
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","/app.jar"]
