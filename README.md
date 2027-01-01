# LedgerGuard

[![Build and browser checks](https://github.com/student-shadman/ledgerguard/actions/workflows/ci.yml/badge.svg)](https://github.com/student-shadman/ledgerguard/actions/workflows/ci.yml)

**[Open the live sandbox](https://ledgerguard-sm.onrender.com) · [60-second demo](docs/DEMO_SCRIPT.md) · [Swagger UI](https://ledgerguard-api-sm.onrender.com/swagger-ui.html)**

What happens if a bank transfer succeeds but the client never receives the reply? LedgerGuard lets you send fictional INR, retry the same request and inspect the two entries that prove how much actually moved. A reviewer can settle suspicious payments, reject them and verify the history.

| Service | Live check |
| --- | --- |
| React + Vite | [Dashboard and simulator](https://ledgerguard-sm.onrender.com) |
| Spring Boot + Neon | [API status](https://ledgerguard-api-sm.onrender.com/api/v1/health) · [Actuator](https://ledgerguard-api-sm.onrender.com/actuator/health) |
| FastAPI + scikit-learn | [Model metrics](https://ledgerguard-risk-sm.onrender.com/health) · [Scoring API](https://ledgerguard-risk-sm.onrender.com/docs) |

Choose **Try Live Demo** or sign in with `user@ledgerguard.demo` or `admin@ledgerguard.demo`. Both use `Sandbox-2027`. The shared demo contains synthetic data, public reviewer access and reversible audit test records. Never enter personal information, real credentials or real payment details. Allow time for the free web services to wake.

## Screenshots

![Review desk showing total balances, transfer activity and the latest held payment](docs/previews/dashboard.png)

[Landing page](docs/previews/landing.png) · [Customer view at 360 pixels](docs/previews/mobile.png)

The [CI browser job](https://github.com/student-shadman/ledgerguard/actions/workflows/ci.yml) captures the landing page, mobile view, review example and dashboard using a fresh H2 database.

## How a transfer works

[Sequence diagram, locking and tradeoffs](docs/ARCHITECTURE.md)

```mermaid
flowchart LR
    UI[React client] -->|Bearer JWT + idempotency key| API[Spring Boot]
    API -->|lock two accounts by UUID| PG[(Neon or H2)]
    API -->|derived features only| ML[Python risk scorer]
    ML -->|score and reasons| API
    API -->|timeout or error| Rules[Java rules]
    Rules --> API
    API -->|approved| Post[Debit and credit]
    API -->|review| Hold[No balance change]
    Hold -->|admin approves and funds rechecked| Post
    API -->|blocked| Stop[No settlement]
    Post --> PG
    API -->|same transaction| Audit[SHA-256 chain]
    Audit --> PG
```

- **Money** lives in BIGINT paise. The UI parses decimal text with BigInt and sends a bounded integer. INR 1.01 is 101 paise. UTC instants use microsecond precision and display in India time.
- **Posting** uses pessimistic UUID-ordered locks and JPA versions. One transaction covers balance changes, both ledger entries, the payment and its audit event. Opening balances are seeded fixtures. A hold reserves no funds, so approval can fail if funds have since moved.
- **Retry semantics** are scoped by sender ownership and request equality. The immutable original receipt survives later review. An exact retry returns HTTP 200 with `X-Idempotent-Replay: true`. Reusing the key for another payload returns 409.
- **Integrity** uses a locked audit head, sequential IDs and SHA-256 over the previous hash, type, entity ID, serialized payload and timestamp. Verification checks links, content and tail. A database owner could rewrite the chain and head together. Independent signatures or external checkpoints would be needed for stronger evidence.
- **Authorization** uses BCrypt and 15-minute HS256 bearer tokens kept in browser memory. Reloading signs you out. CORS permits configured origins. In-memory rate limits reset each minute and apply per service instance. The sandbox is an educational system and has no banking rails.

## Laptop-safe local setup

Use Windows PowerShell, JDK 17, Python 3.14 and Node 24. The three commands below run in separate terminals starting at the repository root. Stop each foreground service with Ctrl+C when finished. Maven is wrapped. H2 runs in memory. No local Docker or database server is required.

### 1. Train, test and start the scorer

```powershell
python -m venv .venv
$env:OPENBLAS_NUM_THREADS="1"
$env:OMP_NUM_THREADS="1"
.\.venv\Scripts\python.exe -m pip install --only-binary=:all: -r fraud-service-python\requirements.txt
Set-Location fraud-service-python
..\.venv\Scripts\python.exe train_model.py
..\.venv\Scripts\python.exe -m pytest -q
..\.venv\Scripts\python.exe -m uvicorn main:app --host 127.0.0.1 --port 8000
```

### 2. Test, package and run the API

```powershell
Set-Location backend-java
$env:MAVEN_OPTS="-Xmx512m -XX:+UseG1GC"
$env:JAVA_TOOL_OPTIONS="-Xmx384m -XX:ActiveProcessorCount=2"
.\mvnw.cmd -B -ntp package
java -Xmx384m -jar target\ledgerguard-1.0.0.jar
```

The default dev profile generates a new signing secret per process. Restarting the JVM resets H2. If the scorer is offline, Java switches to rules after at most 2.5 seconds of waiting on the HTTP call.

### 3. Build and preview the client

```powershell
Set-Location frontend
npm.cmd ci --no-audit --no-fund
npm.cmd run build
npm.cmd run preview
```

Open [the preview](http://localhost:4173) or use `npm.cmd run dev` on localhost port 5173. Use `localhost` for CORS. For API checks run `python docs/smoke.py` at the root with both services up, or use the [REST Client collection](docs/api-smoke-tests.http). The script posts test transfers and resets its tamper fixture.

## API at a glance

Routes below use `/api/v1`. Log in and attach `Authorization: Bearer <token>`. The [OpenAPI JSON](https://ledgerguard-api-sm.onrender.com/v3/api-docs) describes request types.

| Area | Routes |
| --- | --- |
| Identity | POST /auth/register, POST /auth/login, GET /auth/me |
| Balances | GET or POST /accounts, GET /recipients, GET /accounts/{id}/ledger |
| Payments | POST /transfers with Idempotency-Key, GET /transactions, GET /transactions/{id} |
| Insights | GET /analytics/summary, GET /health |
| Reviewers | GET /fraud/review-queue, POST /fraud/{id}/decision with APPROVE or REJECT |
| Audit | GET /audit/verify, admin GET /audit/logs, demo admin POST /audit/simulate-tamper and /audit/reset |

Payments accept page (zero-based, 20 rows), account UUID, status and search. A new account starts at zero. The simulator uses funded fixtures. User history includes transfers in either direction. The admin sees the whole sandbox.

## How to read the risk score

A seeded generator creates 6,500 examples, stratified into 5,200 training and 1,300 test cases. A StandardScaler and 75-tree GradientBoostingClassifier run on CPU. The training script saves a local model and [metrics](fraud-service-python/metrics.json). Only load model files you trained yourself.

| Precision | Recall | F1 | ROC-AUC |
| ---: | ---: | ---: | ---: |
| 0.8209 | 0.5288 | 0.6433 | 0.9578 |

These are held-out synthetic classifier metrics at the model's default decision threshold. Recall means the classifier missed roughly 47% of generated positives there. These figures do not measure real-world performance or the end-to-end review policy. Reasons describe observed signals, without claiming causal attribution.

The API applies a policy for new-device night spikes. Scores 0–39 settle, 40–69 require review and 70–100 block. Java uses completed history, a 30-day average, recent counts and India-local time. Only in demo mode do device IDs prefixed with `sim-` select a reproducible history (₹1,500 average, one recent transfer, 240-day age, 14:00 or 02:00). The model still scores the resulting features.

## Deployment

The running sandbox uses Render static hosting, two free Render web services and a dedicated Neon project. The [blueprint](render.yaml) is for a fresh deployment. Keep a separate database per environment. The committed [.env.example](.env.example) documents shell and host variables. Spring does not load a dotenv file automatically.

1. Create a Neon database. Supply its JDBC URL with verified TLS and credentials in Render's secret settings. Keep the database password separate from the URL.
2. Deploy the Python root and use its HTTPS origin for FRAUD_URL. For Java set SPRING_PROFILES_ACTIVE to prod, supply a random JWT_SECRET of 32 or more bytes and specify CORS_ALLOWED_ORIGINS as exact comma-separated frontend origins without trailing slashes. The Dockerfile is for cloud builds only.
3. Use DEMO_MODE=true only with a new, isolated sandbox. V1 creates the schema in both databases. The demo-only V2 migration supplies fixtures and a transactionally seeded empty database gets 3 users, 4 accounts and 26 payments. Never repurpose a database containing demo credentials for private data.
4. Deploy the frontend from `frontend` with `npm ci && npm run build` and publish `dist`. Set VITE_API_URL and SITE_URL before building. The same settings work on Netlify or Vercel. Verify the final origin against the API allowlist.
5. Test readiness, Swagger and CORS. Use the smoke script only on a disposable demo. The public demo intentionally exposes shared identities, in-memory throttling and a synchronous audit walk. A real deployment would require independent access controls, operational monitoring, backups, reconciliation and model validation.

See [organic launch plan](docs/GROWTH_PLAN.md).
