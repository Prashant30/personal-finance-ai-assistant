# Future Experiment: Local AI for CSV Field Matching

**Status:** Idea only. The current CSV preview uses deterministic aliases and explicit user overrides.

## Goal

Suggest mappings for unfamiliar bank CSV headers while keeping import decisions reviewable. For example, rank whether `Posting Day` maps to `postedDate` or whether `Outflow` maps to `debit`.

## Candidate

Evaluate the open-weight, Apache-2.0 `Qwen/Qwen3-Reranker-0.6B` model. It scores header-to-field candidates; its score is a ranking signal, not a calibrated probability or a guaranteed true/false answer. Try local inference first, then rent a GPU only if needed.

## Proposed flow

1. Reuse a confirmed mapping profile when the CSV layout is already known.
2. Apply deterministic aliases for familiar headers.
3. For remaining headers, score candidate database fields using header names, field definitions, and a few fictional or redacted sample values.
4. Validate the complete mapping in Java: required fields, one-to-one choices, date format, amount direction, and currency.
5. Show the preview to the user. Save only confirmed mappings to SQLite. Never let a model write transactions directly.

## Evaluation before integration

Create several fictional bank layouts with known mappings, including ambiguous headers and reversed amount signs. Compare exact field-match accuracy, false matches, review rate, response time, and local versus rented-GPU cost against the deterministic baseline. If the model adds little value, keep the simpler baseline.

Sources: [Qwen model card](https://huggingface.co/Qwen/Qwen3-Reranker-0.6B), [BAAI alternative](https://huggingface.co/BAAI/bge-reranker-v2-m3).
