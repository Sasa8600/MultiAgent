# Contributing

Thanks for helping! This project is for learning Spring AI multi-agent patterns, so small, clear changes are best.

## Setup
```bash
brew install openjdk@21 maven   # Java 21 + Maven
mvn -q verify                   # build + unit tests
node demo-llm/selftest.js       # scripted LLM self-test
scripts/run-demo.sh             # run everything locally (no API key needed)
```

## Workflow
1. Fork, then branch from `main`: `git checkout -b feat/short-name`
2. Make your change with tests where it makes sense.
3. Run `mvn -B verify` before pushing.
4. Open a pull request using the template and link the issue.

## Commit style
Use short imperative messages, ideally Conventional Commits: `feat: ...`, `fix: ...`, `docs: ...`, `chore: ...`.

## Ground rules
- **Models suggest, code enforces.** Never move a safety check into a prompt.
- Keep all data synthetic. No secrets, no real customer data.
- No `{}` braces in Spring AI system prompts (they are template placeholders); pass dynamic text as parameters.
- Follow `.editorconfig` (LF, UTF-8, 4 spaces for Java, 2 for YAML/JSON/JS).

By contributing you agree your work is licensed under the MIT License, and you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md).
