# Personal Finance AI Assistant

An evidence-backed personal finance assistant built with Java, Spring Boot, SQLite, Spring AI, and an open-source Qwen model served by vLLM.

The project uses **fictional data only**. It is educational and does not provide financial advice.

## What the POC demonstrates

- A Java 25 and Spring Boot 4 REST API.
- Embedded SQLite with versioned Flyway migrations.
- Exact money calculations using integer cents.
- Natural-language questions converted to controlled, validated analytics intents.
- Database-calculated evidence that the LLM may explain but never alter.
- An OpenAI-compatible connection to Qwen3-8B on a temporary Vast.ai GPU.

## Architecture

```text
REST client -> Spring Boot -> structured intent -> validated SQLite query
                    |                                  |
                    +------ vLLM / Qwen3-8B <----------+
                              explanation receives evidence only
```

See [architecture.md](docs/architecture.md) and the [architecture decision records](docs/decisions/).

## Run locally

Prerequisites: Docker Desktop, VS Code, and the Dev Containers extension. Java and Maven are provided by the container.

1. Open this folder in VS Code.
2. Select **Dev Containers: Reopen in Container**.
3. Run:

```bash
./mvnw spring-boot:run
```

The demo profile creates `finance.db` and loads deterministic synthetic transactions. Open:

- Swagger UI: <http://localhost:8080/swagger-ui.html>
- Health: <http://localhost:8080/actuator/health>

List October grocery transactions:

```bash
curl 'http://localhost:8080/api/v1/transactions?startDate=2026-10-01&endDate=2026-10-31&category=GROCERIES'
```

The transaction API works without a GPU. The assistant endpoint returns `503 AI_SERVICE_UNAVAILABLE` until vLLM is connected.

For Docker Compose, `.env` holds the vLLM address and model name. Add your saved
`VLLM_API_KEY=...` there, then run `docker compose up -d --force-recreate`.
Compose reads `.env` automatically, including from new terminals. Do not commit
this file; `.env.example` shows the format without a real key.

## Connect the live model

Follow [Vast.ai setup](docs/vast-ai.md). After opening the SSH tunnel inside the Dev Container, export the model configuration and restart Spring Boot:

```bash
export VLLM_BASE_URL=http://localhost:8000/v1
export VLLM_API_KEY='your-temporary-key'
export VLLM_MODEL=Qwen/Qwen3-8B
./mvnw spring-boot:run
```

Ask a supported question:

```bash
curl -X POST http://localhost:8080/api/v1/assistant/questions \
  -H 'Content-Type: application/json' \
  -d '{"question":"How much did I spend on groceries in October 2026?"}'
```

Supported POC questions cover total spending, category breakdowns, top merchants, and month comparison.

## Import a fictional bank-style CSV

Two fictional bank exports in `src/test/resources/imports/` demonstrate a signed `Amount` column and separate `Debit` / `Credit` columns. The import API uses named sources so the bundled `demo` totals stay reproducible.

Create a source once:

```bash
curl -sS -X POST http://localhost:8080/api/v1/sources \
  -H 'Content-Type: application/json' \
  -d '{"sourceKey":"bank-a","displayName":"Fictional Bank A"}'
```

Preview without saving. Check `parsed.mapping`, `parsed.assumptions`, `parsed.rows`, `parsed.errors`, and `duplicates`:

```bash
curl -sS -F 'file=@src/test/resources/imports/fictional-signed-amount.csv' \
  -F 'sourceKey=bank-a' \
  http://localhost:8080/api/v1/transactions/imports/preview
```

If the preview is correct and has no errors or duplicates, copy its `previewToken` into the confirm request. Upload the **same file and mapping options** again:

```bash
curl -sS -F 'file=@src/test/resources/imports/fictional-signed-amount.csv' \
  -F 'sourceKey=bank-a' -F 'previewToken=PASTE_TOKEN_HERE' \
  http://localhost:8080/api/v1/transactions/imports/confirm
```

View imported rows with `GET /api/v1/transactions?sourceKey=bank-a`. Ask the assistant about that source with `POST /api/v1/assistant/questions?sourceKey=bank-a`; both endpoints default to `demo`. Reuploading the same file reports possible duplicates and blocks the entire import. Confirmed mappings are stored in SQLite and reused on the next preview of the same header layout.

For unfamiliar headers, add form fields such as `-F 'postedDate=When' -F 'merchant=Where' -F 'amount=Value'` to both requests. `amountConvention=POSITIVE_DEBIT` reverses the default sign interpretation; `dateFormat=ISO` or `US` can force a date format. Send an empty mapping value, such as `-F 'amount='`, to remove an unwanted detected mapping. Use fictional data only for now. See [ADR 0006](docs/decisions/0006-csv-import-mapping-preview.md) and [ADR 0007](docs/decisions/0007-source-scoped-confirmed-import.md).

## Test and package

```bash
./mvnw test
docker compose up --build
```

Automated tests use temporary SQLite files and mocked AI collaborators. They never require a GPU or paid service.

## Documentation

- [Architecture](docs/architecture.md)
- [Decision log](docs/decision-log.md)
- [Roadmap](docs/roadmap.md)
- [Demo script](docs/demo.md)
- [Vast.ai setup](docs/vast-ai.md)

## License

[MIT](LICENSE)

