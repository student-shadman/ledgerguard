import React, { useState, useEffect, lazy, Suspense } from 'react'
import { createRoot } from 'react-dom/client'
import {
  ArrowUpRight,
  ArrowRight,
  BookOpenCheck,
  ScanLine,
  ShieldCheck,
  LoaderCircle,
  Layers,
  LockKeyhole,
} from 'lucide-react'
import { base, request, session } from './api'
import './style.css'
const Console = lazy(() => import('./Console'))
export function Brand() {
  return (
    <span className="brand">
      <img width="32" height="35" src="/mark.svg" alt="" />
      LedgerGuard
    </span>
  )
}
export function Loading() {
  return (
    <div className="loading" role="status">
      Loading ledger…
    </div>
  )
}
function Artwork() {
  return (
    <div
      className="art"
      aria-label="Illustration of a ₹1,250 transfer with matching debit and credit"
    >
      <svg viewBox="0 0 540 460" aria-hidden="true">
        <defs>
          <linearGradient id="glass" x2=".85" y2=".8">
            <stop stopColor="#fff" />
            <stop offset="1" stopColor="#c6daff" />
          </linearGradient>
          <linearGradient id="blue" x2=".85" y2=".9">
            <stop stopColor="#709bff" />
            <stop offset=".55" stopColor="#295dff" />
            <stop offset="1" stopColor="#1035b4" />
          </linearGradient>
          <pattern
            id="grid"
            width="18"
            height="18"
            patternUnits="userSpaceOnUse"
          >
            <circle cx="2" cy="2" r="1" fill="#a3bbef" />
          </pattern>
          <pattern id="etch" width="8" height="8" patternUnits="userSpaceOnUse">
            <path d="M0 8L8 0" stroke="#fff" opacity=".21" />
          </pattern>
          <path
            id="slab"
            d="M102 172 Q87 164 103 155 L255 75 Q270 67 285 75 L437 155 Q453 164 438 172 L285 254 Q270 262 255 254Z"
          />
          <clipPath id="cut">
            <use href="#slab" />
          </clipPath>
        </defs>
        <rect width="540" height="460" fill="url(#grid)" opacity=".72" />
        <g stroke="#9ab4f9" strokeDasharray="5 5" fill="none">
          <path d="M27 120L500 377M31 376L506 121M270 15V430M104 167V303M438 168V300" />
        </g>
        <g style={{ filter: 'drop-shadow(0 22px 14px #345acc30)' }}>
          {[144, 78, 0].map((y, i) => (
            <g key={y} transform={'translate(0 ' + y + ')'}>
              {Array.from({ length: 12 }, (_, j) => (
                <use
                  key={j}
                  href="#slab"
                  y={12 - j}
                  fill={i === 2 ? '#1136ad' : '#94b2f5'}
                />
              ))}
              <use
                href="#slab"
                fill={i === 2 ? 'url(#blue)' : 'url(#glass)'}
                stroke="#fff"
                strokeWidth="2"
              />
              <use href="#slab" fill="url(#etch)" />
              {i === 2 && (
                <g clipPath="url(#cut)">
                  {Array.from({ length: 26 }, (_, j) => (
                    <ellipse
                      key={j}
                      cx="370"
                      cy="145"
                      rx={70 + j * 7}
                      ry={36 + j * 4}
                      fill="none"
                      stroke="#cbf3ff"
                      opacity=".34"
                      transform="rotate(-22 370 145)"
                    />
                  ))}
                  <path
                    d="M212 154L270 124L328 154Q319 197 270 209Q217 192 212 154"
                    fill="#fff"
                  />
                  <path
                    d="M245 165L266 177L299 152"
                    stroke="#2453f0"
                    strokeWidth="10"
                    fill="none"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  />
                </g>
              )}
            </g>
          ))}
        </g>
        <path
          d="M64 108H113L168 168M470 342H419L368 310"
          fill="none"
          stroke="#2453f0"
          strokeWidth="1.5"
        />
        {[
          [168, 168],
          [368, 310],
        ].map(([x, y]) => (
          <circle
            key={x}
            cx={x}
            cy={y}
            r="5"
            fill="white"
            stroke="#2453f0"
            strokeWidth="3"
          />
        ))}
      </svg>
      <div className="slip out">
        <small>01 / DEBIT</small>− ₹1,250.00
      </div>
      <div className="slip in">
        <small>02 / CREDIT</small>+ ₹1,250.00
      </div>
    </div>
  )
}
function Landing({ go, demo, busy, health }) {
  const stages = [
    health?.status === 'ok' ? 'API online' : 'Connecting…',
    health?.modelLoaded ? 'Model online' : health ? 'Rules active' : 'Checking…',
    'SHA-256',
  ]
  return (
    <div className="landing">
      <header className="row wide">
        <Brand />
        <nav>
          <a href="#architecture">Architecture</a>
          <a href={base + '/swagger-ui.html'}>
            API docs <ArrowUpRight />
          </a>
          <button onClick={go}>
            Log in <ArrowRight />
          </button>
        </nav>
      </header>
      <main>
        <section className="hero wide">
          <div>
            <div className="eyebrow">
              <i /> BANKING SANDBOX &nbsp; / &nbsp; INR
            </div>
            <h1>
              Move money.
              <br />
              <em>
                Trace every
                <br className="tight" /> rupee.
              </em>
            </h1>
            <p>
              Send a transfer, see how fraud checks work, and follow both sides
              of every payment through a double-entry ledger.
            </p>
            <div className="row">
              <button className="primary" disabled={busy} onClick={demo}>
                {busy ? (
                  <>
                    <LoaderCircle className="spin" /> Connecting…
                  </>
                ) : (
                  <>
                    Try Live Demo <ArrowRight />
                  </>
                )}
              </button>
              <a
                className="btn"
                href="https://github.com/student-shadman/ledgerguard"
              >
                View source <ArrowUpRight />
              </a>
            </div>
            <small>
              <LockKeyhole /> Simulated funds only · No bank details required
            </small>
          </div>
          <Artwork />
        </section>
        <section id="architecture" className="wide">
          <div className="row rule">
            <span className="eyebrow">INSIDE A TRANSFER</span>
            <hr />
            <span className="mono">{busy ? 'CONNECTING…' : '01 — 03'}</span>
          </div>
          <div className="features">
            {[
              [
                Layers,
                'Java ledger',
                'A unique key keeps retries from charging you twice.',
              ],
              [
                ScanLine,
                'Python fraud engine',
                'Inspect the risk score and the signals behind it.',
              ],
              [
                BookOpenCheck,
                'Audit chain',
                'Check every linked SHA-256 record for changes.',
              ],
            ].map(([Icon, title, copy], i) => (
              <article key={title}>
                <div className="row spread">
                  <Icon />
                  <span className="mono">{stages[i]} · 0{i + 1}</span>
                </div>
                <h2>{title}</h2>
                <p>{copy}</p>
              </article>
            ))}
          </div>
        </section>
      </main>
      <footer className="wide row spread">
        <Brand />
        <a href={base + '/swagger-ui.html'}>
          Explore API <ArrowUpRight />
        </a>
      </footer>
    </div>
  )
}
const example = (role) => ({
  email: role + '@ledgerguard.demo',
  password: 'Sandbox-2027',
})
function App() {
  const [view, setView] = useState('home'),
    [user, setUser] = useState(null),
    [busy, setBusy] = useState(false),
    [error, fail] = useState(''),
    [health, setHealth] = useState(null)
  const [form, fill] = useState({ email: '', password: '' })
  function logout() {
    session('')
    setUser(null)
    setView('login')
    fail('')
    fill({ email: '', password: '' })
  }
  useEffect(() => {
    const expired = () => {
      logout()
      fail('Session expired. Log in again.')
    }
    window.addEventListener('expired', expired)
    let active = true,
      timer
    let checked = false
    async function check() {
      if (document.hidden && checked) {
        timer = setTimeout(check, 45000)
        return
      }
      try {
        const data = await request('health')
        if (active) {
          setHealth(data)
          checked = true
        }
      } catch {
        if (active) setHealth(null)
      }
      if (active) timer = setTimeout(check, 45000)
    }
    check()
    return () => {
      active = false
      clearTimeout(timer)
      window.removeEventListener('expired', expired)
    }
  }, [])
  async function login(data, register = false) {
    setBusy(true)
    fail('')
    try {
      const auth = await request(
        register ? 'auth/register' : 'auth/login',
        data,
      )
      session(auth.token)
      setUser(await request('auth/me'))
      setView('console')
    } catch (e) {
      session('')
      fail(e.message)
      setView('login')
      setUser(null)
    } finally {
      setBusy(false)
    }
  }
  const demo = (role) => login(example(role))
  if (user)
    return (
      <Suspense fallback={<Loading />}>
        <Console key={user.sub} {...{ user, logout, health, demo, busy }} />
      </Suspense>
    )
  if (view === 'home')
    return (
      <Landing
        health={health}
        go={() => setView('login')}
        busy={busy}
        demo={() => (health?.demo === false ? setView('login') : demo('user'))}
      />
    )
  const register = view === 'register'
  return (
    <main className="auth">
      <button
        className="plain"
        onClick={() => {
          fail('')
          setView('home')
        }}
      >
        <Brand />
      </button>
      <form
        className="panel"
        onSubmit={(e) => {
          e.preventDefault()
          login(form, register)
        }}
      >
        <ShieldCheck className="symbol" />
        <h1>{register ? 'Create account' : 'Welcome back'}</h1>
        <p>Use fictional details in this shared sandbox.</p>
        {register && (
          <label>
            Full name
            <input
              required
              minLength="2"
              maxLength="80"
              value={form.name || ''}
              onChange={(e) => fill({ ...form, name: e.target.value })}
            />
          </label>
        )}
        <label>
          Email
          <input
            required
            type="email"
            autoComplete="username"
            value={form.email}
            onChange={(e) => fill({ ...form, email: e.target.value })}
          />
        </label>
        <label>
          Password
          <input
            required
            type="password"
            minLength="10"
            maxLength="64"
            autoComplete={register ? 'new-password' : 'current-password'}
            value={form.password}
            onChange={(e) => fill({ ...form, password: e.target.value })}
          />
        </label>
        {error && (
          <p className="bad" role="alert">
            {error}
          </p>
        )}
        <button className="primary" disabled={busy}>
          {busy ? (
            <LoaderCircle className="spin" />
          ) : register ? (
            'Register'
          ) : (
            'Log in'
          )}{' '}
          <ArrowRight />
        </button>
        <button
          type="button"
          className="plain"
          onClick={() => {
            fail('')
            fill({ email: '', password: '' })
            setView(register ? 'login' : 'register')
          }}
        >
          {register ? 'Back to login' : 'Create a new account'}
        </button>
        {!register && health?.demo !== false && (
          <aside>
            <b>Sandbox accounts</b>
            <p className="mono">
              user@ledgerguard.demo
              <br />
              admin@ledgerguard.demo
              <br />
              tara@ledgerguard.demo
              <br />
              Password · Sandbox-2027
            </p>
            <div className="row">
              {['user', 'admin', 'tara'].map((r) => (
                <button type="button" key={r} onClick={() => fill(example(r))}>
                  {r === 'tara'
                    ? 'Fill Tara'
                    : r === 'user'
                      ? 'Fill Demo User'
                      : 'Fill Demo Admin'}
                </button>
              ))}
            </div>
          </aside>
        )}
      </form>
    </main>
  )
}
createRoot(document.getElementById('root')).render(<App />)
