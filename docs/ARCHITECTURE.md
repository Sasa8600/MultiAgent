# Architecture

```
Kafka topic payments.exceptions (or direct publisher)
        |
   CaseIntake --> PiiMasker + InjectionGuard (deterministic)
        |
   CaseOrchestrator  <--- Supervisor agent proposes next step
        |                    PolicyGuard validates it (cannot skip required steps)
        +--> Triage        classify (structured output)
        +--> Investigator  calls ledger tools over MCP  --> ledger-mcp-server
        +--> Compliance    RAG over policy markdown (VectorStore) + cited rule ids
        +--> Resolver      proposes action (+ in-process @Tool: business calendar)
        +--> Judge         LLM-as-judge; low score => Resolver revises once
        |
   PolicyGuard.reconcile / humanReason
        +--> auto-execute (small, confident, low risk)
        +--> AWAITING_APPROVAL --> human approve/reject (four-eyes)
        |
   SSE stream --> UI        Micrometer/OTel --> Prometheus / Jaeger
```

## Patterns used
- **Orchestrator-workers** (Supervisor + specialists) and **evaluator-optimizer** (Judge -> Resolver retry).
- **Models suggest, code enforces**: sanctions hits, amounts >= 10,000, sensitive actions, low confidence, low judge score and injection attempts always reach a person, whatever the model says.
- **Untrusted input**: customer free text is masked, scanned, and always treated as data. Prompts say so and the guard does not rely on the prompt.
- **Typed output** via `ChatClient ... .entity(Record.class)`; **tools** via `@Tool` and MCP (`@McpTool`, streamable HTTP).
- **RAG**: policies chunked per rule id, embedded, retrieved per case; Compliance may only cite what it was given.
- **Evaluation**: golden set -> category/action/human-routing accuracy, injection detection, judge score, p50/p95 latency, token and cost estimates.
- **Provider-agnostic**: any OpenAI-compatible endpoint (Ollama, Groq, OpenAI, the demo stub) via env vars/profiles.

## Operations
Docker images per service, `docker-compose.yml` for the full platform, `k8s/` manifests (non-root, read-only FS, dropped capabilities, NetworkPolicy), `.gitlab-ci.yml` (tests, SAST, secret and dependency scanning, kaniko build, Trivy image scan, manual deploy). Metrics at `/actuator/prometheus`, traces to Jaeger when the `docker` profile is on.

## Known limits
Case store is in memory (restart loses cases); the sanctions list and data are synthetic; token counts are estimates (chars/4); the demo-llm is scripted, so evaluation numbers with it only prove the plumbing, not model quality. Use a real model for meaningful scores.
