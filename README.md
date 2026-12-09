# PayOps Desk: multi-agent payment-exception resolver

[![CI](https://github.com/Sasa8600/MultiAgent/actions/workflows/ci.yml/badge.svg)](https://github.com/Sasa8600/MultiAgent/actions/workflows/ci.yml)
[![CodeQL](https://github.com/Sasa8600/MultiAgent/actions/workflows/codeql.yml/badge.svg)](https://github.com/Sasa8600/MultiAgent/actions/workflows/codeql.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
![Java 21](https://img.shields.io/badge/Java-21-orange) ![Spring AI](https://img.shields.io/badge/Spring%20AI-2.0-green)

A Java 21 / Spring Boot 4 / **Spring AI 2** project: failed bank payments are triaged, investigated, policy-checked and resolved by a team of cooperating LLM agents, with deterministic guardrails, human four-eyes approval, a live UI, and an evaluation harness. All data is synthetic.

Built to mirror a "Software Engineer - AI" role: agentic AI, RAG, MCP, Kafka, evaluation, observability, Docker/Kubernetes, GitLab CI/CD, DevSecOps.

## Run it

**Easiest (no Java needed): UI + simulated backend**
```bash
node dev/mock-api.js        # http://localhost:8080
```

**Real stack, local (no Docker, no API key)**
```bash
brew install openjdk@21 maven      # once
mvn -q verify                      # compiles everything and runs the unit tests
scripts/run-demo.sh                # demo-llm + ledger MCP server + agent-service -> http://localhost:8080
```

**Whole platform (Kafka, Jaeger tracing, Prometheus)**
```bash
docker compose up --build          # UI :8080, Jaeger :16686, Prometheus :9090
```

**Real model instead of the scripted one**
```bash
# Ollama (free, local): ollama pull llama3.1 && ollama pull nomic-embed-text
java -jar agent-service/target/agent-service-*.jar --spring.profiles.active=ollama
# Groq / any OpenAI-compatible API
LLM_API_KEY=... java -jar agent-service/target/agent-service-*.jar --spring.profiles.active=groq
# pgvector instead of the in-memory vector store: build with  mvn -Ppgvector package  and add profile pgvector
```
Then press **Simulate exceptions** in the UI and watch the agents work. Open **Evaluation** and press **Run evaluation**.

## What is inside

| Module | What it is |
|---|---|
| `agent-service` | Spring AI agents (Supervisor, Triage, Investigator, Compliance, Resolver, Judge), orchestration, guardrails, RAG, Kafka intake, REST + SSE API, evaluation harness, UI (`static/`) |
| `ledger-mcp-server` | Separate microservice exposing ledger tools over **MCP** (`get_payment`, `get_account`, `validate_account_number`, `screen_sanctions`, `find_duplicate_payments`) |
| `payops-common` | Shared records, CSV loader, IBAN check |
| `demo-llm` | Zero-dependency OpenAI-compatible server (chat, tool calls, embeddings) so everything runs offline |
| `dev/mock-api.js` | Fake backend for UI work |

See `docs/ARCHITECTURE.md` for design and `docs/INTERVIEW-NOTES.md` for how this maps to the job description.

## Verification status (be honest in interviews)

The sandbox this was generated in could not reach Maven Central, so the Java code was **not built with Maven here**. It was compiled with `javac` against hand-written stubs of the Spring/MCP APIs and its 31 unit tests ran against a JUnit shim; the UI and the demo-llm were tested for real (Playwright, Node). Expect to run `mvn -q verify` once and fix small dependency or API-name drift (Spring AI 2 and Boot 4 are new). The pure logic (guardrails, scoring, parsing, data integrity) is covered by tests.

## Contributing, security, license
[CONTRIBUTING](CONTRIBUTING.md) · [Code of Conduct](CODE_OF_CONDUCT.md) · [Security policy](SECURITY.md) · [MIT License](LICENSE)
