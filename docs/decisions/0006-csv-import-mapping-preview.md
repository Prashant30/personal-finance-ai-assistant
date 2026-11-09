# ADR 0006: Map Bank CSVs Before Import

- **Status:** Accepted
- **Decision:** Parse CSV with Apache Commons CSV. Recognize common header aliases, normalize signed amounts or separate debit/credit columns, and return a preview with row errors before any database writes. Keep mapping assumptions visible.
- **Reasons:** Bank exports use different field names and amount conventions. Deterministic parsing is inexpensive and auditable; it does not require a GPU. Preview prevents an incorrect mapping from silently changing financial totals.
- **Tradeoff:** Automatic aliases cannot understand every export. Unknown layouts require explicit field-to-header overrides; a later UI can make this user-friendly. The preview currently accepts ISO or US dates, USD only, and files up to 1 MB or 1,000 rows.
- **Next:** Confirmed import, reusable source profiles, and duplicate detection are specified in [ADR 0007](0007-source-scoped-confirmed-import.md). AI may suggest unknown mappings later, but cannot approve or execute imports.
