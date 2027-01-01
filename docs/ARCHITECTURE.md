# Transfer lifecycle

```mermaid
sequenceDiagram
    actor Customer
    participant API as Java
    participant DB as PostgreSQL or H2
    participant Risk as FastAPI
    actor Reviewer
    Customer->>API: JWT, Idempotency-Key and integer paise
    API->>DB: Begin and lock min(UUID), max(UUID)
    API->>DB: Check ownership and stored receipt
    alt Same key and matching body
        API-->>Customer: Original receipt and replay header
    else Fresh payment
        API->>DB: Check balances, status and 30-day context
        API->>Risk: Eight features without names or account IDs
        alt Unavailable or invalid response
            API->>API: Apply fallback rules
        else Model loaded
            Risk-->>API: Score, decision, reasons and latency
        end
        API->>DB: Store original receipt
        opt Score below 40
            API->>DB: Update both balances and post both entries
        end
        API->>DB: Lock audit head, append event and commit
        API-->>Customer: Receipt and scoring mode
    end
    opt Held for review
        Reviewer->>API: Approve or reject
        API->>DB: Lock payment and require pending status
        opt Approve
            API->>DB: Lock ordered pair, recheck, settle
        end
        API->>DB: Update status and reviewer, append audit event, commit
    end
```

## Guarantees and tradeoffs

Account locks serialize transfers touching the same balances. The stable UUID ordering prevents the A-to-B versus B-to-A cycle. Review first locks one existing payment. A new payment never requests a write lock on that existing payment. All writers acquire the audit head last. The head serializes audit append operations across JVMs and makes gap detection independent of rolled-back attempts.

An aliasing key with a different payload gets 409. A successful replay still describes the original outcome. Query the transaction by ID to see its current state after review. Balance checks run again on approval because held transfers reserve no funds.

The service deliberately keeps both account locks during a bounded scoring call so recent activity and balance checks apply to the serialized transfer. A sleeping scorer can delay another transfer on either account. Five pooled connections, per-instance minute limits and a 2.5-second scoring deadline bound some contention. Production sizing would require explicit load tests.

The ledger endpoint pairs both entries for each completed transaction involving the selected account. It does not expose a counterparty’s running balance. The current account balance includes its opening fixture. The ledger does not represent an external deposit or withdrawal rail.

## Audit scope

The audit endpoint verifies the hash chain and stored tip. It does not compare live account rows to a separate trusted statement or detect a privileged rewrite of every record. Simulate DB Tamper appends a test event and changes only that event’s payload. Reset restores just the known demo payload; it never recalculates hashes or repairs arbitrary corruption.

## Deployment boundaries

The scorer receives derived integer amounts, frequency, local hour, device and city novelty flags, channel and account age. Its public API is stateless. It cannot authorize or execute a transfer. Demo fixture inputs are accepted only when explicitly enabled. Use an isolated database for the shared public demo. Do not store real customer information in it.
