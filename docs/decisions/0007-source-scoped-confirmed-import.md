# ADR 0007: Source-Scoped Confirmed CSV Import

- **Status:** Accepted
- **Decision:** Keep the bundled data under source `demo`. Each CSV import targets a separately named source. Preview returns the parsed rows, duplicate candidates, and a token tied to the file and mapping. Confirmation rechecks the same file, then writes all rows and the mapping profile in one transaction. Any invalid or duplicate row blocks the whole import.
- **Reasons:** Separate sources preserve reproducible demo totals and avoid combining overlapping fictional exports. Confirm-before-write makes mapping mistakes visible. A source-scoped bank transaction ID avoids collisions between accounts.
- **Tradeoff:** Clients upload the file twice. Files without transaction IDs use a deterministic fingerprint of normalized row values; two genuinely identical transactions in one source will be flagged for review. The POC does not yet provide a manual duplicate-resolution flow.
- **Data retained:** Transactions and confirmed mapping settings in SQLite. Raw CSV files and preview contents are not stored.
- **Future:** Personal-bank uploads need authentication, account isolation, data retention rules, and a privacy review. A local reranker is only an optional mapping suggestion tool.
