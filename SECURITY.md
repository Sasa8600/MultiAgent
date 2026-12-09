# Security Policy

This is a learning / showcase project. All data is synthetic and it is not meant for production use as-is, but we still take security reports seriously.

## Reporting a vulnerability

Please **do not open a public issue**. Use GitHub's private reporting instead:
**Security tab -> Report a vulnerability** (https://github.com/Sasa8600/MultiAgent/security/advisories/new).

Include what you found, how to reproduce it, and the impact. You can expect a first reply within about 7 days.

## Scope notes

- The REST/SSE API has no authentication by default; do not expose it to the internet.
- Never commit API keys. Use environment variables (`LLM_API_KEY`) and keep `.env` out of git.
- LLM output is treated as untrusted: guardrails in code (not the model) enforce limits and approvals.

## Supported versions

Only the latest commit on `main` is supported.
