import json
from pathlib import Path
from time import perf_counter
from typing import Literal
import joblib
from fastapi import FastAPI
from pydantic import BaseModel, ConfigDict, Field
from train_model import features

app = FastAPI(title="LedgerGuard Risk")
model = joblib.load("model.joblib")
metrics = json.loads(Path("metrics.json").read_text())


class Payment(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    amount_paise: int = Field(gt=0, le=9007199254740991)
    user_avg_amount_paise: int = Field(gt=0, le=9007199254740991)
    tx_count_last_10m: int = Field(ge=0, le=1000000)
    hour_of_day: int = Field(ge=0, le=23)
    is_new_device: bool
    is_new_city: bool
    account_age_days: int = Field(ge=0, le=100000)
    channel: Literal["WEB", "UPI", "API", "CARD"]


@app.get("/health")
def health():
    return dict(status="ok", model_loaded=True, version="1.0", metrics=metrics)


@app.post("/score")
def score(p: Payment):
    start = perf_counter()
    row = features(p.amount_paise, p.user_avg_amount_paise, p.tx_count_last_10m,
                   p.hour_of_day, p.is_new_device, p.is_new_city, p.account_age_days, p.channel)
    risk = round(float(model.predict_proba([row])[0, 1]) * 100)
    reasons = [text for match, text in [
        (row[1] >= 50, f"Amount is {row[1] // 10}.{row[1] % 10}× the 30-day average"),
        (row[4], "Unfamiliar device"), (row[5], "New city"),
        (row[2] >= 4, f"{row[2]} transfers in ten minutes"),
        (row[3], "Late-night activity"), (row[6], "Account under a week old"),
        (p.amount_paise >= 2500000, "Large payment"), (row[7], "API payment")
    ] if match]
    # Policy overlay holds first-device night spikes for manual review.
    if row[4] and row[3] and p.amount_paise >= 2500000:
        if row[5] or row[2] >= 4:
            risk = max(85, risk)
        elif risk < 70:
            risk = max(55, risk)
    decision = "BLOCK" if risk >= 70 else "REVIEW" if risk >= 40 else "APPROVE"
    return dict(risk_score=risk, decision=decision, reasons=reasons[:4] or ["Usual payment pattern"],
                latency_ms=round((perf_counter() - start) * 1000, 2))
