import React, { useState, useEffect, useRef } from 'react'
import {
  LayoutDashboard,
  Wallet,
  ArrowLeftRight,
  BookOpen,
  ShieldAlert,
  Link2,
  LogOut,
  PanelLeft,
  Menu,
  ArrowUpRight,
  ArrowRight,
  RotateCw,
  ShieldCheck,
  ChevronRight,
  ChevronLeft,
  LoaderCircle,
  Plus,
  Users,
  Search,
} from 'lucide-react'
import { Brand, Loading } from './main'
import { request, money, date, short } from './api'
function useRead(path, version = 0) {
  const [data, set] = useState(null),
    [error, fail] = useState(''),
    [retry, again] = useState(0)
  useEffect(() => {
    let active = true
    set(null)
    fail('')
    if (path)
      request(path)
        .then((d) => {
          if (active) set(d)
        })
        .catch((e) => {
          if (active) fail(e.message)
        })
    return () => {
      active = false
    }
  }, [path, version, retry])
  return [
    data,
    error ? (
      <div className="bad" role="alert">
        {error} <button onClick={() => again(retry + 1)}>Retry</button>
      </div>
    ) : !data ? (
      <Loading />
    ) : null,
  ]
}
function Status({ value }) {
  return (
    <span className={'badge ' + value}>
      {{
        FLAGGED_REVIEW: 'In review',
        COMPLETED: 'Completed',
        BLOCKED: 'Blocked',
      }[value] || value}
    </span>
  )
}
function Pager({ page, set, length }) {
  return (
    <div className="row pager">
      <button
        aria-label="Previous page"
        disabled={!page}
        onClick={() => set(page - 1)}
      >
        <ChevronLeft />
      </button>
      Page {page + 1}
      <button
        aria-label="Next page"
        disabled={length < 20}
        onClick={() => set(page + 1)}
      >
        <ChevronRight />
      </button>
    </div>
  )
}
function Rows({ rows }) {
  if (!rows.length) return <p>No payments match this view.</p>
  return (
    <div>
      {rows.map((row) => (
        <details key={row.id}>
          <summary>
            <span>
              <b>{row.description}</b>
              <small>
                {date(row.created_at)} · {row.channel}
              </small>
            </span>
            <Status value={row.status} />
            <strong>{money(row.amount_paise)}</strong>
            <ChevronRight />
          </summary>
          <div className="detail">
            <b>
              {row.sender} → {row.recipient}
            </b>
            <p>
              Risk {row.fraud_score}/100 · {row.scoring_mode} ·{' '}
              {JSON.parse(row.fraud_reasons).join(' · ')}
            </p>
            <code>{row.id}</code>
          </div>
        </details>
      ))}
    </div>
  )
}
function AccountPicker({ accounts, value, onChange, all = false }) {
  return (
    <select
      aria-label="Account"
      value={value}
      onChange={(e) => onChange(e.target.value)}
    >
      {all && <option value="">All accounts</option>}
      {accounts.map((a) => (
        <option key={a.id} value={a.id}>
          {a.accountNumber}
          {!all && ' · ' + money(a.balancePaise)}
        </option>
      ))}
    </select>
  )
}
function History({ accounts }) {
  const [page, set] = useState(0),
    [filter, update] = useState({ status: '', account: '' }),
    [search, type] = useState('')
  const change = (values) => {
    set(0)
    update({ ...filter, ...values })
  }
  const [rows, loading] = useRead(
    'transactions?' + new URLSearchParams({ ...filter, page }),
  )
  return (
    <section className="panel">
      <form
        className="filters"
        onSubmit={(e) => {
          e.preventDefault()
          change({ search })
        }}
      >
        <AccountPicker
          accounts={accounts}
          value={filter.account}
          all
          onChange={(account) => change({ account })}
        />
        <select
          aria-label="Payment status"
          value={filter.status}
          onChange={(e) => change({ status: e.target.value })}
        >
          <option value="">All statuses</option>
          <option value="COMPLETED">Completed</option>
          <option value="FLAGGED_REVIEW">In review</option>
          <option value="BLOCKED">Blocked</option>
        </select>
        <input
          aria-label="Search payments"
          placeholder="Description or account"
          maxLength={100}
          value={search}
          onChange={(e) => type(e.target.value)}
        />
        <button>
          <Search /> Search
        </button>
      </form>
      {loading || (
        <>
          <Rows rows={rows} />
          <Pager page={page} set={set} length={rows.length} />
        </>
      )}
    </section>
  )
}
function Chart({ data }) {
  const [risk, toggle] = useState(false),
    [idx, select] = useState(6)
  const series = risk ? data.risky : data.amounts,
    max = Math.max(...series, 1)
  const label = (i) =>
    new Date(Date.parse(data.start) + i * 86400000).toLocaleDateString(
      'en-IN',
      { timeZone: 'UTC', day: 'numeric', month: 'short' },
    )
  const val = (i) => (risk ? series[i] + ' elevated' : money(series[i]))
  return (
    <section className="panel chart">
      <div className="row spread">
        <h2>Transfer activity</h2>
        <div className="row tabs">
          {['Volume', 'Risk'].map((t, i) => (
            <button
              key={t}
              aria-pressed={risk === !!i}
              onClick={() => toggle(!!i)}
            >
              {t}
            </button>
          ))}
        </div>
      </div>
      <p>
        {label(idx)} · <b>{val(idx)}</b>
      </p>
      <div className="bars">
        {series.map((n, i) => (
          <button
            aria-label={label(i) + ' ' + val(i)}
            className={idx === i ? 'sel' : ''}
            key={i}
            onFocus={() => select(i)}
            onMouseEnter={() => select(i)}
            onClick={() => select(i)}
          >
            <span style={{ height: 3 + (92 * n) / max + '%' }} />
            <small>{label(i)}</small>
          </button>
        ))}
      </div>
    </section>
  )
}
function Overview({ accounts, nav, admin, refresh }) {
  const [data, loading] = useRead('analytics/summary'),
    [recent, wait] = useRead('transactions'),
    [check, checking] = useRead('audit/verify')
  const [error, fail] = useState(''),
    [busy, lock] = useState(false)
  async function open() {
    lock(true)
    try {
      await request('accounts', {})
      refresh()
    } catch (e) {
      fail(e.message)
    } finally {
      lock(false)
    }
  }
  return (
    <>
      {loading || (
        <>
          <section className="kpis">
            {[
              [
                Wallet,
                'Total balance',
                money(
                  accounts.reduce((n, a) => n + BigInt(a.balancePaise), 0n),
                ),
              ],
              [ArrowLeftRight, 'Transfers today', data.today],
              [ShieldAlert, 'Flagged for review', data.flagged],
              [
                ShieldCheck,
                'Audit integrity',
                checking || (
                  <Status value={check.valid ? 'Valid' : 'Tampered'} />
                ),
              ],
            ].map(([Icon, name, value]) => (
              <article key={name}>
                <div className="row">
                  <Icon />
                  {name}
                </div>
                <div className="num">{value}</div>
              </article>
            ))}
          </section>
          <div className="split">
            <Chart data={data} />
            <section className="panel">
              <div className="row spread">
                <h2>{admin ? 'Risk distribution' : 'Your accounts'}</h2>
                {!admin && (
                  <button disabled={busy} onClick={open}>
                    <Plus /> Open
                  </button>
                )}
              </div>
              {error && <p role="alert">{error}</p>}
              {admin ? (
                <>
                  {['low', 'medium', 'high'].map((k) => (
                    <p key={k} className="row spread">
                      {k.toUpperCase()} risk <b>{data[k + '_risk']}</b>
                    </p>
                  ))}
                  <p>
                    Blocked value <strong>{money(data.saved)}</strong>
                  </p>
                </>
              ) : accounts.length ? (
                accounts.map((a) => (
                  <button
                    key={a.id}
                    className="acct"
                    onClick={() => nav('Ledger', a.id)}
                  >
                    <code>{a.accountNumber}</code>
                    <strong>{money(a.balancePaise)}</strong>
                  </button>
                ))
              ) : (
                <p>Open an INR account to start.</p>
              )}
            </section>
          </div>
        </>
      )}
      <section className="panel">
        <div className="row spread">
          <h2>Recent payments</h2>
          <button className="plain" onClick={() => nav('Payments')}>
            View all <ArrowUpRight />
          </button>
        </div>
        {wait || <Rows rows={recent.slice(0, 5)} />}
      </section>
    </>
  )
}
function Ledger({ accounts, chosen }) {
  const [id, set] = useState(chosen || accounts[0]?.id)
  const [rows, loading] = useRead(id && 'accounts/' + id + '/ledger')
  if (!id) return <p>Open an account in Overview first.</p>
  const total = (key) => rows.reduce((n, r) => n + BigInt(r[key] || 0), 0n)
  const balanced =
    rows?.length &&
    rows.every((r) => r.debit > 0 && r.debit === r.credit) &&
    total('debit') === total('credit')
  return (
    <section className="panel">
      <div className="row spread">
        <AccountPicker {...{ accounts, value: id, onChange: set }} />
        {!!rows?.length && (
          <Status value={balanced ? 'Balanced' : 'Mismatch'} />
        )}
      </div>
      <p>Both sides of each completed transfer involving this account.</p>
      {loading ||
        (rows.length ? (
          <table>
            <thead>
              <tr>
                <th>Posting</th>
                <th>Debit</th>
                <th>Credit</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id}>
                  <td>
                    {r.description}
                    <small>
                      {r.sender} → {r.recipient}
                    </small>
                  </td>
                  <td>{money(r.debit)}</td>
                  <td>{money(r.credit)}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr>
                <th>Total</th>
                <th>{money(total('debit'))}</th>
                <th>{money(total('credit'))}</th>
              </tr>
            </tfoot>
          </table>
        ) : (
          <p>No entries yet. Completed payments will appear here.</p>
        ))}
    </section>
  )
}
function Transfer({ accounts, health, refresh, nav }) {
  const [people, loading] = useRead('recipients')
  const [from, source] = useState(accounts[0]?.id),
    [to, target] = useState(''),
    [amount, change] = useState('1250.00'),
    [description, note] = useState('Lunch split'),
    [channel, via] = useState('UPI')
  const [newDevice, device] = useState(false),
    [newCity, city] = useState(false),
    [night, late] = useState(false)
  const [key, renew] = useState(() => crypto.randomUUID()),
    [result, show] = useState(),
    [error, fail] = useState(''),
    [busy, lock] = useState(false)
  const receiptRef = useRef()
  useEffect(() => {
    if (result && !result.replayed && window.innerWidth < 781)
      receiptRef.current?.scrollIntoView({ block: 'center' })
  }, [result])
  const options = people?.filter((p) => p.id !== from) || [],
    recipient =
      options.find((p) => p.id === to) ||
      options.find((p) => !accounts.some((a) => a.id === p.id)) ||
      options[0]
  if (!from)
    return (
      <button onClick={() => nav('Overview')}>Open an account first</button>
    )
  if (loading) return loading
  if (!recipient)
    return (
      <button onClick={() => nav('Overview')}>
        Open another account to receive funds
      </button>
    )
  const sender = accounts.find((a) => a.id === from)
  function preset(i) {
    change(i ? '30000' : '1250.00')
    device(i > 0)
    city(i === 2)
    late(i === 2)
    via('UPI')
    note(['Lunch split', 'Equipment deposit', 'Overnight purchase'][i])
    fail('')
  }
  const parts = amount.split('.')
  const paise = /^\d{1,14}(\.\d{1,2})?$/.test(amount)
    ? BigInt(parts[0]) * 100n + BigInt((parts[1] || '').padEnd(2, '0'))
    : 0n
  const invalid =
    paise <= 0n
      ? 'Enter an amount with up to two decimal places.'
      : paise > BigInt(sender.balancePaise)
        ? 'Amount exceeds your balance.'
        : ''
  async function send(e) {
    e.preventDefault()
    if (busy || (!result && invalid)) return
    const body = result?.payment || {
      from,
      to: recipient.id,
      amountPaise: Number(paise),
      description,
      channel,
      device: newDevice ? 'sim-' + key : 'home',
      city: newCity ? 'Kolkata' : 'Mumbai',
      night,
    }
    fail('')
    lock(true)
    try {
      show(await request('transfers', body, key))
    } catch (e) {
      fail(e.message)
    } finally {
      lock(false)
    }
  }
  return (
    <div className="split transfer">
      <form className="panel" onSubmit={send}>
        <fieldset disabled={busy || !!result}>
          <label>
            From
            <AccountPicker
              accounts={accounts}
              value={from}
              onChange={(v) => {
                source(v)
                target('')
              }}
            />
          </label>
          <label>
            Recipient
            <select
              value={recipient.id}
              onChange={(e) => target(e.target.value)}
            >
              {options.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.full_name} · {p.account_number}
                </option>
              ))}
            </select>
          </label>
          <div className="fields">
            <label>
              Amount (₹)
              <input
                inputMode="decimal"
                required
                value={amount}
                maxLength={17}
                onChange={(e) => change(e.target.value)}
              />
            </label>
            <label>
              Channel
              <select value={channel} onChange={(e) => via(e.target.value)}>
                {['UPI', 'WEB', 'CARD', 'API'].map((k) => (
                  <option key={k}>{k}</option>
                ))}
              </select>
            </label>
          </div>
          {invalid && <small className="bad">{invalid}</small>}
          <label>
            Payment note
            <input
              required
              pattern="[A-Za-z0-9 .,'\x2F\x2D]{1,120}"
              maxLength="120"
              value={description}
              onChange={(e) => note(e.target.value)}
            />
          </label>
        </fieldset>
        <label>
          Idempotency-Key
          <input className="mono" readOnly value={key} />
        </label>
        {error && (
          <p className="bad" role="alert">
            {error}
          </p>
        )}
        <button className="primary" disabled={busy || (!result && !!invalid)}>
          {busy ? (
            <LoaderCircle className="spin" />
          ) : result ? (
            <RotateCw />
          ) : (
            <ArrowRight />
          )}
          {result ? 'Replay Same Key' : 'Send transfer'}
        </button>
        {result && (
          <button type="button" onClick={refresh} disabled={busy}>
            New transfer
          </button>
        )}
      </form>
      {result ? (
        <section ref={receiptRef} className="panel receipt" aria-live="polite">
          <div className="row spread">
            <h2>Transfer receipt</h2>
            <Status value={result.status} />
          </div>
          {result.replayed && (
            <p className="good">Original receipt returned. No second debit.</p>
          )}
          <div className="dial" style={{ '--score': result.riskScore + '%' }}>
            <strong>
              {result.riskScore}
              <small>risk / 100</small>
            </strong>
          </div>
          <div className="mono">{result.scoringMode}</div>
          {result.reasons.map((r) => (
            <p key={r}>{r}</p>
          ))}
          <hr />
          {result.status === 'COMPLETED' ? (
            <>
              <p>
                Debit · {sender.accountNumber}{' '}
                <strong>−{money(result.payment.amountPaise)}</strong>
              </p>
              <p>
                Credit · {recipient.account_number}{' '}
                <strong>+{money(result.payment.amountPaise)}</strong>
              </p>
              <button onClick={() => nav('Ledger', from)}>
                Inspect ledger <ArrowRight />
              </button>
            </>
          ) : (
            <p>
              No funds moved.{' '}
              {result.status === 'BLOCKED'
                ? 'Transfer blocked.'
                : 'Awaiting admin review.'}
            </p>
          )}
        </section>
      ) : (
        <aside className="panel">
          <div className="row">
            <ShieldAlert />
            <h2>Fraud simulator</h2>
          </div>
          {health?.demo ? (
            <>
              <p>
                Choose a scenario or combine signals. New-device scenarios use a
                fixed sample history.
              </p>
              <div className="row tabs">
                {['Normal', 'Review', 'Block'].map((name, i) => (
                  <button key={name} disabled={busy} onClick={() => preset(i)}>
                    {name}
                  </button>
                ))}
              </div>
              {[
                [newDevice, device, 'New device'],
                [newCity, city, 'New city · Kolkata'],
                [night, late, 'Late night · 02:00 IST'],
              ].map(([value, set, name]) => (
                <label className="toggle" key={name}>
                  <input
                    type="checkbox"
                    checked={value}
                    disabled={busy}
                    onChange={(e) => set(e.target.checked)}
                  />
                  {name}
                </label>
              ))}
              <small>
                Try Review to hold ₹30,000. Block adds a new city and late-night
                activity.
              </small>
            </>
          ) : (
            <p>Simulation is available in demo mode.</p>
          )}
        </aside>
      )}
    </div>
  )
}
function Review({ nav }) {
  const [v, update] = useState(0),
    [rows, loading] = useRead('fraud/review-queue', v)
  const [pending, confirm] = useState(),
    [message, notify] = useState(''),
    [busy, lock] = useState(false)
  const modal = useRef()
  async function decide() {
    lock(true)
    try {
      const data = await request('fraud/' + pending.row.id + '/decision', {
        decision: pending.action,
      })
      notify(
        data.status === 'COMPLETED'
          ? 'Approved and settled.'
          : 'Payment blocked.',
      )
      update(v + 1)
    } catch (e) {
      notify(e.message)
    } finally {
      lock(false)
      modal.current.close()
    }
  }
  return (
    <>
      <dialog ref={modal} onCancel={(e) => busy && e.preventDefault()}>
        <h2>
          {pending?.action === 'APPROVE' ? 'Settle' : 'Block'}{' '}
          {pending && money(pending.row.amount_paise)}?
        </h2>
        <p>This decision is final.</p>
        <div className="row">
          <button disabled={busy} onClick={() => modal.current.close()}>
            Cancel
          </button>
          <button className="primary" disabled={busy} onClick={decide}>
            {busy ? <LoaderCircle className="spin" /> : 'Confirm decision'}
          </button>
        </div>
      </dialog>
      {message && (
        <p className="toast" role="status">
          {message}
        </p>
      )}
      {loading ||
        (rows.length ? (
          rows.map((row) => (
            <article className="panel review" key={row.id}>
              <div className="row spread">
                <h2>{row.description}</h2>
                <strong>{money(row.amount_paise)}</strong>
              </div>
              <p className="mono">
                {row.sender} → {row.recipient} · {date(row.created_at)}
              </p>
              <div className="row">
                Risk {row.fraud_score}/100{' '}
                <progress max="100" value={row.fraud_score} />
              </div>
              <p>{JSON.parse(row.fraud_reasons).join(' · ')}</p>
              <div className="row">
                {['APPROVE', 'REJECT'].map((action) => (
                  <button
                    key={action}
                    className={action === 'APPROVE' ? 'primary' : 'danger'}
                    onClick={() => {
                      confirm({ row, action })
                      modal.current.showModal()
                    }}
                  >
                    {action === 'APPROVE'
                      ? 'Approve & Settle'
                      : 'Block Permanently'}
                  </button>
                ))}
              </div>
            </article>
          ))
        ) : (
          <button onClick={() => nav('Payments')}>
            Queue clear · View payments
          </button>
        ))}
    </>
  )
}
function Audit({ health, admin }) {
  const [page, set] = useState(0),
    [v, update] = useState(0),
    [rows, loading] = useRead(admin ? 'audit/logs?page=' + page : null, v)
  const [result, show] = useState(),
    [busy, lock] = useState(false),
    [error, fail] = useState('')
  async function run(action) {
    lock(true)
    fail('')
    try {
      show(
        await request('audit/' + action, action === 'verify' ? undefined : {}),
      )
      if (action !== 'verify') {
        set(0)
        update(v + 1)
      }
    } catch (e) {
      fail(e.message)
    } finally {
      lock(false)
    }
  }
  return (
    <>
      <section className="panel">
        <h2>SHA-256 integrity check</h2>
        <p>
          Recompute every record from genesis and compare the final hash to the
          stored chain head.
        </p>
        <div className="row">
          <button
            disabled={busy}
            className="primary"
            onClick={() => run('verify')}
          >
            {busy ? <LoaderCircle className="spin" /> : <ShieldCheck />}Verify
            Chain Integrity
          </button>
          {admin && health?.demo && (
            <>
              <button
                disabled={busy}
                className="danger"
                onClick={() => run('simulate-tamper')}
              >
                Simulate DB Tamper
              </button>
              <button disabled={busy} onClick={() => run('reset')}>
                Reset test
              </button>
            </>
          )}
        </div>
        {admin && health?.demo && (
          <small>Changes a shared test record only. Reset after testing.</small>
        )}
        {error && <p className="bad">{error}</p>}
        {result && (
          <p role="status" key={v} className={result.valid ? 'good' : 'bad'}>
            {result.valid
              ? 'Chain valid · ' + result.totalRecords + ' records verified'
              : 'Tamper detected at record #' + result.brokenAtId}
          </p>
        )}
      </section>
      {admin &&
        (loading || (
          <section className="panel">
            {rows.map((r) => (
              <article className="block" key={r.id}>
                <b>
                  #{r.id} · {r.event_type}
                </b>
                <small>{date(r.created_at)}</small>
                <code title={r.prev_hash + ' → ' + r.record_hash}>
                  {short(r.prev_hash)} → {short(r.record_hash)}
                </code>
              </article>
            ))}
            <Pager page={page} set={set} length={rows.length} />
          </section>
        ))}
    </>
  )
}
export default function Console({ user, logout, health, demo, busy }) {
  const admin = user.role === 'ADMIN'
  const [view, go] = useState('Overview'),
    [chosen, choose] = useState(),
    [small, collapse] = useState(false),
    [open, toggle] = useState(false),
    [v, update] = useState(0)
  const [accounts, loading] = useRead('accounts', v)
  const pages = {
    Overview: [LayoutDashboard, Overview],
    ...(!admin ? { Transfer: [ArrowLeftRight, Transfer] } : {}),
    Payments: [Wallet, History],
    Ledger: [BookOpen, Ledger],
    ...(admin ? { 'Review queue': [ShieldAlert, Review] } : {}),
    'Audit chain': [Link2, Audit],
  }
  const Page = pages[view]?.[1] || Overview
  function nav(name, id) {
    choose(id)
    go(name)
    toggle(false)
    update((n) => n + 1)
    window.scrollTo(0, 0)
  }
  return (
    <div
      className={'shell ' + (small ? 'compact ' : '') + (open ? 'open' : '')}
    >
      {open && (
        <button
          className="veil"
          aria-label="Close navigation"
          onClick={() => toggle(false)}
        />
      )}
      <aside className="side">
        <Brand />
        <nav>
          {Object.entries(pages).map(([name, [Icon]]) => (
            <button
              aria-label={name}
              title={name}
              className={name === view ? 'active' : ''}
              key={name}
              onClick={() => nav(name)}
            >
              <Icon />
              <span>{name}</span>
            </button>
          ))}
        </nav>
        <div className="bottom">
          <small>
            {user.name} · {user.role}
          </small>
          {health?.demo && (
            <button
              disabled={busy}
              aria-label="Switch role"
              title="Switch role"
              onClick={() => demo(admin ? 'user' : 'admin')}
            >
              <Users />
              <span>Switch to {admin ? 'user' : 'admin'}</span>
            </button>
          )}
          <button onClick={logout} aria-label="Sign out" title="Sign out">
            <LogOut />
            <span>Sign out</span>
          </button>
        </div>
      </aside>
      <main>
        <header className="row spread">
          <button
            className="desktop plain"
            aria-label="Collapse menu"
            onClick={() => collapse(!small)}
          >
            <PanelLeft />
          </button>
          <button
            className="mobile plain"
            aria-label="Open menu"
            onClick={() => toggle(true)}
          >
            <Menu />
          </button>
          <div className="engine">
            <i />
            {health?.modelLoaded
              ? 'Fraud Engine: Live (ML)'
              : 'Rule Fallback (Waking ML…)'}
          </div>
        </header>
        <div className="workspace">
          <div className="row spread">
            <div>
              <div className="eyebrow">
                {admin ? 'ADMIN' : 'CUSTOMER'} /{' '}
                {health?.demo ? 'SANDBOX' : 'INR'}
              </div>
              <h1>{view}</h1>
            </div>
            {!admin && view === 'Overview' && (
              <button className="primary" onClick={() => nav('Transfer')}>
                Make transfer <ArrowUpRight />
              </button>
            )}
          </div>
          {loading || (
            <Page
              key={view + v}
              {...{
                accounts,
                chosen,
                admin,
                nav,
                health,
                refresh: () => nav(view),
              }}
            />
          )}
        </div>
      </main>
    </div>
  )
}
