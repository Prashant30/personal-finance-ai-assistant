# Demo Script

Use these questions for a repeatable live demonstration. The values below come from the committed fictional CSV and should appear in the API evidence regardless of the model's wording.

| Question | Expected evidence |
|---|---|
| How much did I spend on groceries in October 2026? | `USD 201.05` |
| What were my top three merchants in October 2026? | Oak Street Apartments `1650.00`, Fresh Market `201.05`, City Electric `78.50` |
| Show my October 2026 spending by category. | Housing is highest at `1650.00`; total across categories is `2257.53` |
| Compare my total spending in September and October 2026. | September `2237.82`, October `2257.53`, difference `19.71` |

Verification rule: treat the `evidence` array as authoritative. Model prose is presentation, not the source of financial calculations.

## Live POC checkpoint

Qwen3-8B on a Vast.ai RTX 3090 returned the expected evidence for October grocery spending (`201.05`), September versus October totals (`2237.82`, `2257.53`, difference `19.71`), and October category breakdown (sum `2257.53`). This confirms the path from the local Spring Boot app through the SSH tunnel to vLLM and back to SQLite-backed calculations. Results may vary in wording between runs; check the evidence values.

## CSV import checkpoint

The fictional signed-amount CSV was previewed under source `bank-a`. The preview mapped all five headers, parsed three rows with the expected directions, and found no errors or duplicates. Confirmation imported three rows and saved the mapping profile. A second preview matched that profile and flagged all three rows as already present. The separate debit/credit fixture was previewed under `bank-b`, parsed the same three amounts with the expected directions, and imported three rows with no errors or duplicates. Source-specific transaction queries returned 73 rows for `demo` and 3 rows each for `bank-a` and `bank-b`.

