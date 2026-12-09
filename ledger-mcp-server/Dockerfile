# Build from the repository root:  docker build -f ledger-mcp-server/Dockerfile -t payops/ledger-mcp-server .
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /src
COPY pom.xml .
COPY payops-common ./payops-common
COPY ledger-mcp-server ./ledger-mcp-server
COPY agent-service/pom.xml ./agent-service/pom.xml
RUN mvn -q -B -pl ledger-mcp-server -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 payops
WORKDIR /app
COPY --from=build /src/ledger-mcp-server/target/ledger-mcp-server-*.jar /app/app.jar
USER 10001
EXPOSE 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
