#!/usr/bin/env bash
# Starts demo-llm, ledger MCP server and agent-service locally (no Docker, no API keys). Needs Java 21, Maven, Node 18+.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p .run
cleanup() { kill $(cat .run/*.pid 2>/dev/null) 2>/dev/null || true; rm -f .run/*.pid; }
trap cleanup EXIT INT TERM

mvn -q -B -DskipTests package
node demo-llm/server.js > .run/demo-llm.log 2>&1 & echo $! > .run/demo-llm.pid
java -jar ledger-mcp-server/target/ledger-mcp-server-*.jar > .run/ledger.log 2>&1 & echo $! > .run/ledger.pid
for i in $(seq 1 60); do curl -fs localhost:8081/actuator/health >/dev/null 2>&1 && break; sleep 1; done
echo "Open http://localhost:8080  (Ctrl+C to stop; logs in .run/)"
java -jar agent-service/target/agent-service-*.jar
