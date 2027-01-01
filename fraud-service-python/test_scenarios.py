from test_api import normal, post


def test_review_fixture():
    fixture = dict(normal, amount_paise=3000000, user_avg_amount_paise=150000,
                   is_new_device=True, hour_of_day=14, account_age_days=240)
    result = post("/score", json=fixture).json()
    assert result["decision"] == "REVIEW"
    assert 40 <= result["risk_score"] < 70
    assert 2 <= len(result["reasons"]) <= 4


def test_strict_types_and_bounds():
    for field, value in [("amount_paise", "100"), ("hour_of_day", 24),
                         ("channel", "OTHER"), ("is_new_device", 1),
                         ("tx_count_last_10m", -1)]:
        assert post("/score", json={**normal, field: value}).status_code == 422
