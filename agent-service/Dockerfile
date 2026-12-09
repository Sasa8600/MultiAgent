# Build from the repository root:  docker build -f agent-service/Dockerfile -t payops/agent-service .
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /src
COPY pom.xml .
COPY payops-common ./payops-common
COPY agent-service ./agent-service
COPY ledger-mcp-server/pom.xml ./ledger-mcp-server/pom.xml
RUN mvn -q -B -pl agent-service -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 payops
WORKDIR /app
COPY --from=build /src/agent-service/target/agent-service-*.jar /app/app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
