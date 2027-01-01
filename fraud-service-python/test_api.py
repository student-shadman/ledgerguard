import asyncio
import httpx
from main import app

async def request(method, path, **kwargs):
    async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://test") as client:
        return await client.request(method, path, **kwargs)


def get(path):
    return asyncio.run(request("GET", path))


def post(path, **kwargs):
    return asyncio.run(request("POST", path, **kwargs))
normal = dict(amount_paise=25000, user_avg_amount_paise=100000, tx_count_last_10m=1,
              hour_of_day=12, is_new_device=False, is_new_city=False, account_age_days=300, channel="UPI")


def test_health():
    r = get("/health")
    assert r.status_code == 200 and r.json()["metrics"]["roc_auc"] > .8


def test_normal():
    r = post("/score", json=normal).json()
    assert r["decision"] == "APPROVE" and 0 <= r["risk_score"] < 40


def test_attack():
    r = post("/score", json=dict(normal, amount_paise=9000000, tx_count_last_10m=8,
                    hour_of_day=2, is_new_device=True, is_new_city=True)).json()
    assert r["decision"] == "BLOCK" and r["risk_score"] >= 70 and len(r["reasons"]) >= 2


def test_invalid():
    for body in [{}, dict(normal, amount_paise=-5), dict(normal, amount_paise=2.5)]:
        assert post("/score", json=body).status_code == 422

