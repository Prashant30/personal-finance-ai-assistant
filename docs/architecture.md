# Architecture

## Runtime flow

```mermaid
flowchart LR
    Client[REST / Swagger] --> API[Spring Boot API]
    API --> Intent[Structured intent extraction]
    Intent -->|validated intent + source| Analytics[Java analytics service]
    Analytics --> SQLite[(SQLite)]
    SQLite -->|exact evidence| Analytics
    Analytics --> Explain[LLM explanation]
    Explain --> API
    Intent <-->|OpenAI-compatible API| Qwen[Qwen3-8B on vLLM]
    Explain <-->|SSH tunnel| Qwen
    CSV[CSV upload] --> Preview[Mapping and validation preview]
    Preview -->|confirmed import| SQLite
```

The LLM has no database credentials and cannot submit SQL. It selects one of five fixed intents. Java validates all parameters before executing repository-owned SQL. Monetary evidence is returned to the API caller, making model statements independently checkable. Analytics and transaction queries default to the bundled `demo` source; callers may select a separately imported source.

## Modules

- `transaction`: transaction model, filtering, persistence, and demo-data loading.
- `transaction.importing`: deterministic CSV parsing, mapping profiles, duplicate checks, and confirmed imports.
- `analytics`: read-only aggregate queries.
- `assistant`: intent extraction, validation, orchestration, and explanations.
- `common`: shared pagination and API error handling.

This is a modular monolith. The boundaries are visible without adding network calls, deployment units, or distributed failure modes.

## Failure behavior

- Invalid filters or model-generated parameters return HTTP 400.
- An unavailable or malformed model response returns HTTP 503 only from the assistant endpoint.
- Transaction browsing and database health do not depend on the GPU.
- Unsupported questions return a constrained successful response describing the POC capabilities.

