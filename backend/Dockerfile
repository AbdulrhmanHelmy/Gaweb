FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
RUN mvn -B package -DskipTests
FROM eclipse-temurin:21-jre
COPY --from=build /src/target/*.jar /app.jar
USER 10001
ENTRYPOINT ["java","-Xmx256m","-jar","/app.jar"]
