# A 60-second LedgerGuard walkthrough

Open [LedgerGuard](https://ledgerguard-sm.onrender.com) and let the free services wake before starting the clock. [API readiness](https://ledgerguard-api-sm.onrender.com/api/v1/health) should show modelLoaded true. The walkthrough also works with the rule fallback. Use fictional details only.

| Time | Action | Evidence |
| --- | --- | --- |
| 0–7 s | Select **Try Live Demo**. | Kabir’s INR accounts, transfer activity and audit badge load. |
| 7–15 s | **Make transfer** → keep ₹1,250 and Tara → **Send transfer**. | Debit and credit match. Read the score and mode. |
| 15–21 s | **Replay Same Key**. | The original receipt returns with no second debit. |
| 21–30 s | **New transfer** → **Review** in Fraud simulator → **Send transfer**. | A ₹30,000 payment from a new device is held. No funds move. |
| 30–42 s | **Switch to admin** → **Review queue** → find the latest Equipment deposit → **Approve & Settle** or **Block Permanently** → **Confirm decision**. | The reviewed item leaves the queue. Approval rechecks available funds. |
| 42–48 s | **Ledger** → select LG-1001-4180. | The Balanced badge compares both entries for every posted transfer. |
| 48–54 s | **Audit chain** → **Verify Chain Integrity**. | The verifier checks the entire chain. |
| 54–60 s | **Simulate DB Tamper** → show the red alert → **Reset test**. | A dedicated test record fails verification, then the chain returns to valid. |

On narrow screens, the upper-left menu contains navigation and the role switch. The public sandbox is shared. Match the latest note and timestamp before reviewing. Always reset the test record.

For an immediate denial use **Block** instead of **Review**. This adds Kolkata and 02:00 IST to the new-device fixture. A direct block never enters the review queue. If repeated approvals deplete the first account, log in with **Fill Tara** to send funds back to Kabir or restart an isolated H2 demo.

**Manual login** uses `user@ledgerguard.demo` or `admin@ledgerguard.demo` and the public sandbox password `Sandbox-2027`. Never reuse it.
