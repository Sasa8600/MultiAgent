# Interview notes: mapping to the job description

| Job asks for | Where it is here |
|---|---|
| Java, Spring Boot, microservices | Two services (agent-service, ledger-mcp-server), shared module, virtual threads |
| GenAI / agentic AI, multi-agent orchestration | Supervisor + 5 workers, evaluator-optimizer loop (`orchestration/CaseOrchestrator`) |
| LangChain/LangGraph-style frameworks, MCP | Spring AI `ChatClient`, tools, MCP server + client (Java equivalent of the LangChain/LangGraph ideas) |
| RAG, vector databases | `rag/` + SimpleVectorStore; pgvector via Maven + Spring profile |
| AI evaluation | `eval/` harness, golden.csv, LLM-as-judge, UI Evaluation page |
| Kafka / streaming | Kafka intake (`payops.kafka.enabled`), compose runs Redpanda |
| Docker / Kubernetes, GitLab CI/CD, DevSecOps | Dockerfiles, `k8s/`, `.gitlab-ci.yml` with SAST, secret/dependency/image scans |
| JUnit / testing | 31 unit tests: guardrails, scoring, parsing, chunking, data integrity |
| Observability | Micrometer + OTel, Prometheus, Jaeger, per-agent latency/token stats |

## Questions to be ready for
1. **Why a supervisor and guard instead of one prompt?** Separation of concerns, testable steps, deterministic safety. The guard overrides the model.
2. **How do you stop prompt injection?** Mask and scan input, treat it as data, never let it change routing; injection => human. Cases in golden.csv test it.
3. **How do you know it works?** Golden set + judge + metrics; track accuracy, human-routing, latency, cost per release in CI.
4. **Why MCP?** Tools become a separate, reusable, independently deployable service with its own access control (NetworkPolicy).
5. **What would you do for production?** Persistent store, outbox/idempotent Kafka consumer, real identity for approvers, PII vault, rate limits, model fallback, audit log export, red-team suite.
6. **Honest limits**: see README verification status and docs/ARCHITECTURE.md known limits.
