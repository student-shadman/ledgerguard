FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /code
COPY pom.xml .
COPY src src
ENV MAVEN_OPTS="-Xmx512m -XX:+UseG1GC"
RUN mvn -B -ntp package -DskipTests
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /code/target/ledgerguard-1.0.0.jar app.jar
USER 10001
ENTRYPOINT ["java","-Xmx256m","-XX:ActiveProcessorCount=2","-XX:+UseSerialGC","-Xss512k","-jar","app.jar"]
