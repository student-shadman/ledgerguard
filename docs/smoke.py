"""Live sandbox checks. Only uses fictional accounts and holds in DEMO_MODE."""
from urllib.request import Request, urlopen
import json
import sys
from uuid import uuid4

host = sys.argv[1] if len(sys.argv) > 1 else 'http://localhost:8080'
origin = sys.argv[2] if len(sys.argv) > 2 else 'http://localhost:5173'
root = host + '/api/v1/'


def call(path, token=None, data=None, key=None, replay=False):
    headers = {'Origin': origin}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    if key:
        headers['Idempotency-Key'] = key
    if data is not None:
        headers['Content-Type'] = 'application/json'
        data = json.dumps(data).encode()
    with urlopen(Request(root + path, data, headers), timeout=150) as response:
        assert response.headers.get('Access-Control-Allow-Origin') == origin
        if key:
            assert response.headers['X-Idempotent-Replay'] == str(replay).lower()
        result = json.load(response)
        print(response.status, path, result.get('status', '') if isinstance(result, dict) else '', flush=True)
        return result


def login(role):
    return call('auth/login', data=dict(email=role+'@ledgerguard.demo', password='Sandbox-2027'))['token']


assert call('health')['demo']
user = login('user')
admin = login('admin')
assert call('auth/me', user)['role'] == 'USER'
accounts = call('accounts', user)
sender = accounts[0]
other = next(p for p in call('recipients', user) if p['full_name'] == 'Tara Iyer')
payment = {'from': sender['id'], 'to': other['id'], 'channel': 'UPI', 'amountPaise': 12500,
           'description': 'Coffee', 'city': 'Mumbai', 'device': 'home', 'night': False}
key = str(uuid4())
receipt = call('transfers', user, payment, key)
assert receipt['status'] == 'COMPLETED'
assert receipt == call('transfers', user, payment, key, True)
assert call('accounts', user)[0]['balancePaise'] == sender['balancePaise'] - payment['amountPaise']
print(receipt['scoringMode'], receipt['riskScore'])
hold = dict(payment, device='sim-smoke', amountPaise=3000000, description='Equipment deposit')
for decision in ['APPROVE', 'REJECT']:
    key = str(uuid4())
    review = call('transfers', user, hold, key)
    print(review['scoringMode'], review['riskScore'])
    assert review['status'] == 'FLAGGED_REVIEW'
    ident = review['id']
    assert any(t['id'] == ident for t in call('fraud/review-queue', admin))
    status = 'COMPLETED' if decision == 'APPROVE' else 'BLOCKED'
    assert call('fraud/'+ident+'/decision', admin, dict(decision=decision))['status'] == status
    assert call('transactions/'+ident, user)['status'] == status
    assert call('transfers', user, hold, key, True) == review
assert call('transfers', user, dict(hold, night=True, city='Kolkata'), str(uuid4()))['status'] == 'BLOCKED'
entries = call('accounts/'+sender['id']+'/ledger', user)
assert entries and all(t['debit'] == t['credit'] > 0 for t in entries)
assert len(call('analytics/summary', user)['amounts']) == 7
assert call('transactions?status=BLOCKED&search=deposit', user)
assert call('audit/logs', admin)
assert call('audit/verify', admin)['valid']
try:
    assert not call('audit/simulate-tamper', admin, {})['valid']
    assert call('audit/verify', admin)['brokenAtId']
finally:
    assert call('audit/reset', admin, {})['valid']
for path in ['/swagger-ui.html', '/v3/api-docs', '/actuator/health']:
    with urlopen(host + path, timeout=60) as response:
        assert response.status == 200
        print(path, response.status)
print('All checks passed')
