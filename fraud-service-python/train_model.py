"""Reproducible, synthetic data only. Monetary inputs are integer paise."""
import json
import joblib
import numpy as np
from sklearn.ensemble import GradientBoostingClassifier
from sklearn.metrics import precision_score, recall_score, f1_score, roc_auc_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import make_pipeline
from sklearn.preprocessing import StandardScaler


def features(amount, average, count, hour, device, city, days, channel):
    return [amount // 10000, (amount * 10) // max(1, average), count,
            int(hour < 5), int(device), int(city), int(days < 7),
            int(channel == "API"), int(channel == "CARD")]


def train():
    rng = np.random.default_rng(42)
    rows, labels = [], []
    for _ in range(6500):
        avg = int(rng.integers(20000, 400000))
        amount = max(1, avg * int(rng.lognormal(2.2, 1.45)) // 10)
        hour = int(rng.integers(24))
        count = int(rng.poisson(1 if rng.random() < .8 else 6))
        device, city = rng.random(2) < [.23, .19]
        row = features(amount, avg, count, hour, device, city, rng.integers(180),
                       rng.choice(["CARD", "WEB", "API", "UPI"]))
        risk = (2 * (row[1] >= 50) + (amount >= 2500000) + 2 * int(device)
                + 2 * int(city) + 2 * (count >= 4) + row[3] + row[6] + row[7])
        rows.append(row)
        labels.append(int(risk + rng.normal(0, 1.05) >= 5))
    x, xt, y, yt = train_test_split(rows, labels, test_size=.2, random_state=42, stratify=labels)
    model = make_pipeline(StandardScaler(), GradientBoostingClassifier(
        random_state=42, n_estimators=75, max_depth=3))
    model.fit(x, y)
    pred = model.predict(xt)
    metrics = dict(precision=precision_score(yt, pred), recall=recall_score(yt, pred),
                   f1=f1_score(yt, pred), roc_auc=roc_auc_score(yt, model.predict_proba(xt)[:, 1]))
    metrics = {key: round(float(value), 4) for key, value in metrics.items()}
    joblib.dump(model, "model.joblib")
    with open("metrics.json", "w") as file:
        json.dump(metrics, file, indent=2)
    print(metrics)


if __name__ == "__main__":
    train()
