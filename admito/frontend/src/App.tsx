import { createPortal } from 'react-dom'
import { FormEvent, useEffect, useMemo, useRef, useState } from 'react'
import { AvatarContent, ForcePassword, ProfilePage, useProfile } from './Profile'
import { useClinicName } from './Clinic'
import { announceChange, useAutoRefresh, DeletePatientModal } from './Live'
import { VisitControls, VisitModal, PatientCheckout, CheckInModal, PrintReceipt } from './VisitControls'

type IconName =
  | 'activity'
  | 'arrow'
  | 'bell'
  | 'calendar'
  | 'card'
  | 'check'
  | 'chevron'
  | 'clipboard'
  | 'clock'
  | 'dashboard'
  | 'dots'
  | 'file'
  | 'heart'
  | 'logout'
  | 'menu'
  | 'people'
  | 'plus'
  | 'search'
  | 'settings'
  | 'shield'
  | 'stethoscope'
  | 'x'

function Icon({ name, size = 20 }: { name: IconName; size?: number }) {
  const paths: Record<IconName, React.ReactNode> = {
    activity: <><path d="M3 12h4l2.5-7 4.5 14 2.5-7H21" /></>,
    shield: <><path d="M12 3l7 3v5c0 5-3.2 8.3-7 10-3.8-1.7-7-5-7-10V6l7-3z" /></>,
    arrow: <><path d="M5 12h14M13 6l6 6-6 6" /></>,
    bell: <><path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4" /></>,
    calendar: <><rect x="3" y="5" width="18" height="16" rx="2" /><path d="M16 3v4M8 3v4M3 10h18" /></>,
    card: <><rect x="3" y="5" width="18" height="14" rx="2" /><path d="M3 10h18M7 15h3" /></>,
    check: <><path d="m5 12 4 4L19 6" /></>,
    chevron: <><path d="m9 18 6-6-6-6" /></>,
    clipboard: <><rect x="5" y="4" width="14" height="17" rx="2" /><path d="M9 4V2h6v2M9 9h6M9 13h6M9 17h4" /></>,
    clock: <><circle cx="12" cy="12" r="9" /><path d="M12 7v5l3 2" /></>,
    dashboard: <><rect x="3" y="3" width="7" height="7" rx="1" /><rect x="14" y="3" width="7" height="7" rx="1" /><rect x="3" y="14" width="7" height="7" rx="1" /><rect x="14" y="14" width="7" height="7" rx="1" /></>,
    dots: <><circle cx="5" cy="12" r="1" fill="currentColor" stroke="none" /><circle cx="12" cy="12" r="1" fill="currentColor" stroke="none" /><circle cx="19" cy="12" r="1" fill="currentColor" stroke="none" /></>,
    file: <><path d="M6 2h8l4 4v16H6zM14 2v5h5M9 13h6M9 17h6" /></>,
    heart: <><path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8l1.1 1.1L12 21l7.8-7.5 1.1-1.1a5.5 5.5 0 0 0-.1-7.8Z" /></>,
    logout: <><path d="M10 17l5-5-5-5M15 12H3M14 3h6v18h-6" /></>,
    menu: <><path d="M4 7h16M4 12h16M4 17h16" /></>,
    people: <><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75" /></>,
    plus: <><path d="M12 5v14M5 12h14" /></>,
    search: <><circle cx="11" cy="11" r="7" /><path d="m20 20-4-4" /></>,
    settings: <><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.9l.1.1-2.8 2.8-.1-.1a1.7 1.7 0 0 0-1.9-.3 1.7 1.7 0 0 0-1 1.6v.2h-4V21a1.7 1.7 0 0 0-1-1.6 1.7 1.7 0 0 0-1.9.3l-.1.1L4.2 17l.1-.1a1.7 1.7 0 0 0 .3-1.9A1.7 1.7 0 0 0 3 14H2.8v-4H3a1.7 1.7 0 0 0 1.6-1 1.7 1.7 0 0 0-.3-1.9L4.2 7 7 4.2l.1.1a1.7 1.7 0 0 0 1.9.3A1.7 1.7 0 0 0 10 3V2.8h4V3a1.7 1.7 0 0 0 1 1.6 1.7 1.7 0 0 0 1.9-.3l.1-.1L19.8 7l-.1.1a1.7 1.7 0 0 0-.3 1.9 1.7 1.7 0 0 0 1.6 1h.2v4H21a1.7 1.7 0 0 0-1.6 1Z" /></>,
    stethoscope: <><path d="M6 3v5a4 4 0 0 0 8 0V3M4 3h4M12 3h4M10 13v2a5 5 0 0 0 10 0v-1" /><circle cx="20" cy="11" r="2" /></>,
    x: <><path d="m6 6 12 12M18 6 6 18" /></>,
  }
  return <svg aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">{paths[name]}</svg>
}

const nav = [
  { label: 'Dashboard', icon: 'dashboard' as IconName },
  { label: 'Patients', icon: 'people' as IconName },
  { label: 'Visits', icon: 'calendar' as IconName },
  { label: 'Procedures', icon: 'stethoscope' as IconName },
  { label: 'Discounts', icon: 'card' as IconName },
  { label: 'Staff accounts', icon: 'settings' as IconName },
  { label: 'Activity logs', icon: 'file' as IconName },
]

const initialVisits: Array<{ id: string; patient: string; initials: string; reason: string; status: string; time: string; wait: string; tone: string }> = []

const statusClass: Record<string, string> = {
  'Waiting': 'status waiting',
  'Being attended': 'status attending',
  'Ready for discharge': 'status ready',
  'Checked out': 'status complete',
}

function Splash() {
  return <div className="splash">
    <div className="splash-mark"><Icon name="heart" size={32} /><span className="pulse-line" /></div>
    <div className="splash-word">admito<span>.</span></div>
    <p>Care, coordinated.</p>
    <div className="load-track"><span /></div>
  </div>
}

function Login({ onLogin, onRegister }: { onLogin: (role: 'admin' | 'patient', username: string, mustChange: boolean) => void; onRegister: () => void }) {
  const clinic = useClinicName()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [portal, setPortal] = useState<'admin' | 'patient'>('patient')
  const isAdminPortal = portal === 'admin'

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!username.trim() || !password) {
      setError('Enter your username and password.')
      return
    }
    setError('')
    setSubmitting(true)
    try {
      const response = await fetch('/api/login', {
        method: 'POST',
        credentials: 'include',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: username.trim(), password, portal: isAdminPortal ? 'ADMIN' : 'USER' }),
      })
      const result = await response.json()
      if (!response.ok) throw new Error(result.error || 'Sign in failed.')
      onLogin(result.role === 'ADMIN' ? 'admin' : 'patient', result.username, !!result.mustChangePassword)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to reach the Admito server.')
    } finally {
      setSubmitting(false)
    }
  }

  return <div className="login-page">
    <section className="login-story">
      <div className="story-orb one"/><div className="story-orb two"/>
      <div className="login-brand"><span><Icon name="heart" size={24}/></span><strong>admito<em>.</em></strong></div>
      <div className="story-copy"><span className="story-tag"><i/> Care, coordinated</span><h1>Better clinic days<br/>start <em>here.</em></h1><p>A calm, connected experience for every patient and every member of your care team.</p>
        <div className="story-points"><span><Icon name="check" size={15}/> Secure account access</span><span><Icon name="check" size={15}/> Real-time visit updates</span><span><Icon name="check" size={15}/> Simple billing and records</span></div>
      </div>
      <div className="story-footer">{clinic && <span>{clinic}</span>}<span>Clinic management, thoughtfully designed.</span></div>
    </section>
    <section className="login-side">
      <form className="login-form" onSubmit={submit}>
        <div className="mobile-login-brand"><span><Icon name="heart" size={21}/></span><strong>admito<em>.</em></strong></div>
        <p className="eyebrow">Welcome back</p><h2>Sign in to Admito</h2><p className="login-subtitle">Choose your portal and enter your credentials.</p>
        <div className="portal-toggle" role="tablist" aria-label="Sign in as">
          <button type="button" role="tab" aria-selected={isAdminPortal} className={isAdminPortal ? 'on' : ''} onClick={() => { setPortal('admin'); setError('') }}><Icon name="shield" size={17}/> Administrator</button>
          <button type="button" role="tab" aria-selected={!isAdminPortal} className={!isAdminPortal ? 'on' : ''} onClick={() => { setPortal('patient'); setError('') }}><Icon name="people" size={17}/> Patient</button>
        </div>
        {error && <div className="login-error" role="alert"><Icon name="activity" size={16}/>{error}</div>}
        <label>Username<div className="login-input"><Icon name="people" size={17}/><input autoFocus autoComplete="username" value={username} onChange={e => setUsername(e.target.value)} placeholder={isAdminPortal ? 'Enter your admin username' : 'e.g. maria.santos'}/></div></label>
        <label>Password<div className="login-input"><Icon name="settings" size={17}/><input type={showPassword ? 'text' : 'password'} autoComplete="current-password" value={password} onChange={e => setPassword(e.target.value)} placeholder="Enter your password"/><button type="button" onClick={() => setShowPassword(v => !v)}>{showPassword ? 'Hide' : 'Show'}</button></div></label>
        <div className="login-actions single"><button className={`login-submit ${submitting ? 'loading' : ''}`} disabled={submitting}>{submitting ? <><i/> Signing you in…</> : <>Sign in as {isAdminPortal ? 'Administrator' : 'Patient'} <Icon name="arrow" size={17}/></>}</button></div>
        {!isAdminPortal && <p className="login-switch">New to Admito? <button type="button" onClick={onRegister}>Create patient account</button></p>}
      </form>
    </section>
  </div>
}

function Register({ onBack }: { onBack: () => void }) {
  const clinic = useClinicName()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!username.trim() || password.length < 6 || password !== confirm) {
      setError(password !== confirm ? 'Passwords do not match.' : 'Complete all fields. Password must be at least 6 characters.')
      return
    }
    setError('')
    setSubmitting(true)
    try {
      const response = await fetch('/api/register', {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: username.trim(), password, confirm }),
      })
      const result = await response.json()
      if (!response.ok) throw new Error(result.error || 'Registration failed.')
      onBack()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to register.')
    } finally { setSubmitting(false) }
  }

  return <div className="login-page">
    <section className="login-story">
      <div className="story-orb one"/><div className="story-orb two"/>
      <div className="login-brand"><span><Icon name="heart" size={24}/></span><strong>admito<em>.</em></strong></div>
      <div className="story-copy"><span className="story-tag"><i/> Patient registration</span><h1>Your care journey<br/>starts <em>here.</em></h1><p>Create your patient account to check in, follow your visit, review bills, and access receipts.</p></div>
      <div className="story-footer">{clinic && <span>{clinic}</span>}<span>Clinic management, thoughtfully designed.</span></div>
    </section>
    <section className="login-side">
      <form className="login-form" onSubmit={submit}>
        <div className="mobile-login-brand"><span><Icon name="heart" size={21}/></span><strong>admito<em>.</em></strong></div>
        <p className="eyebrow">Patient registration</p><h2>Create account</h2><p className="login-subtitle">Create a user account to access the patient portal.</p>
        {error && <div className="login-error"><Icon name="activity" size={16}/>{error}</div>}
        <label>Username<div className="login-input"><Icon name="people" size={17}/><input autoFocus value={username} onChange={e => setUsername(e.target.value)} placeholder="Choose a username" required maxLength={50}/></div></label>
        <label>Password (min 6)<div className="login-input"><Icon name="settings" size={17}/><input type={showPassword ? 'text' : 'password'} value={password} onChange={e => setPassword(e.target.value)} placeholder="Create a password" required minLength={6}/></div></label>
        <label>Confirm password<div className="login-input"><Icon name="settings" size={17}/><input type={showPassword ? 'text' : 'password'} value={confirm} onChange={e => setConfirm(e.target.value)} placeholder="Confirm your password" required/></div></label>
        <label className="show-password"><input type="checkbox" checked={showPassword} onChange={e => setShowPassword(e.target.checked)}/> Show password</label>
        <div className="login-actions"><button className={`login-submit ${submitting ? 'loading' : ''}`} disabled={submitting}>{submitting ? <><i/> Creating account…</> : 'Register'}</button><button className="secondary register-button" type="button" onClick={onBack}>Back</button></div>
      </form>
    </section>
  </div>
}

function PageSkeleton() {
  return <div className="skeleton-page" aria-label="Loading page">
    <div className="sk-line sk-title" />
    <div className="sk-line sk-sub" />
    <div className="sk-grid">{[1,2,3,4].map(x => <div className="sk-card" key={x}><span /><i /><b /></div>)}</div>
    <div className="sk-table">{[1,2,3,4,5].map(x => <div key={x}><span /><span /><span /><span /></div>)}</div>
  </div>
}

function Dashboard({ visits, pendingPayments, username, onNavigate, onOpenDetail, patientCount, logs }: { visits: typeof initialVisits; pendingPayments: number; username: string; onNavigate: (page: string) => void; onOpenDetail: (id: string) => void; patientCount: number; logs: any[] }) {
  const [filter, setFilter] = useState('All visits')
  const visible = filter === 'All visits' ? visits : visits.filter(v => v.status === filter)
  const count = (status: string) => visits.filter(visit => visit.status === status).length
  const today = new Intl.DateTimeFormat('en-US', { weekday: 'long', month: 'long', day: 'numeric' }).format(new Date())
  const [now, setNow] = useState(Date.now())
  useEffect(() => { const t = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(t) }, [])
  const ago = (value: unknown) => {
    if (!value) return '—'
    const diff = Math.max(0, Math.floor((now - new Date(String(value)).getTime()) / 1000))
    if (diff < 60) return `${diff}s ago`
    if (diff < 3600) return `${Math.floor(diff / 60)} min ago`
    if (diff < 86400) return `${Math.floor(diff / 3600)}h ago`
    return `${Math.floor(diff / 86400)}d ago`
  }
  const logTone = (type: string) => {
    if (type?.startsWith('PAY')) return { cls: 'green', icon: 'check' as IconName }
    if (type === 'STATUS') return { cls: 'blue', icon: 'stethoscope' as IconName }
    if (type === 'CHECK_IN') return { cls: 'coral', icon: 'plus' as IconName }
    if (type?.includes('PROCEDURE')) return { cls: 'lilac', icon: 'clipboard' as IconName }
    if (type === 'PATIENT_SAVE') return { cls: 'lilac', icon: 'people' as IconName }
    if (type === 'DISCOUNT') return { cls: 'green', icon: 'card' as IconName }
    return { cls: 'blue', icon: 'activity' as IconName }
  }
  const recentLogs = logs.slice(0, 5)
  return <>
    <header className="page-heading">
      <div><p className="eyebrow">{today}</p><h1>Good morning, <em>{username}.</em></h1><p>Here’s what’s happening at your clinic today.</p></div>
      <button className="primary" onClick={() => onNavigate('Patients')}><Icon name="plus" size={18} /> New patient</button>
    </header>

    <section className="stats-grid" aria-label="Visit summary">
      <article className="stat-card coral"><div className="stat-top"><span className="stat-icon"><Icon name="clock" /></span><span className="trend">In queue</span></div><strong>{String(count('Waiting')).padStart(2, '0')}</strong><h3>Waiting</h3><p>Patients awaiting attention</p><span className="bar"><i style={{width:`${Math.min(100, count('Waiting') * 20)}%`}} /></span></article>
      <article className="stat-card blue"><div className="stat-top"><span className="stat-icon"><Icon name="stethoscope" /></span><span className="trend">In progress</span></div><strong>{String(count('Being attended')).padStart(2, '0')}</strong><h3>Being attended</h3><p>Currently in consultation</p><span className="bar"><i style={{width:`${Math.min(100, count('Being attended') * 25)}%`}} /></span></article>
      <article className="stat-card green"><div className="stat-top"><span className="stat-icon"><Icon name="check" /></span><span className="trend">Ready</span></div><strong>{String(count('Ready for discharge')).padStart(2, '0')}</strong><h3>For discharge</h3><p>Awaiting checkout</p><span className="bar"><i style={{width:`${Math.min(100, count('Ready for discharge') * 33)}%`}} /></span></article>
      <article className="stat-card violet"><div className="stat-top"><span className="stat-icon"><Icon name="card" /></span><span className={`trend ${pendingPayments > 0 ? 'attention' : ''}`}>{pendingPayments > 0 ? 'Needs action' : 'Clear'}</span></div><strong>{String(pendingPayments).padStart(2, '0')}</strong><h3>Pending payments</h3><p>Awaiting cashier confirmation</p><span className="bar"><i style={{width:`${Math.min(100, pendingPayments * 20)}%`}} /></span></article>
      <article className="stat-card teal"><div className="stat-top"><span className="stat-icon"><Icon name="people" /></span><span className="trend">Total registered</span></div><strong>{String(patientCount).padStart(2, '0')}</strong><h3>Total patients</h3><p>Registered in system</p><span className="bar"><i style={{width:`${Math.min(100, patientCount * 2)}%`}} /></span></article>
    </section>

    <section className="dashboard-grid">
      <article className="panel visits-panel">
        <div className="panel-head"><div><h2>Active visits</h2><p>Live patient queue and visit status</p></div><span className="live"><i /> Live</span></div>
        <div className="filter-row">
          {['All visits','Waiting','Being attended','Ready for discharge'].map(f => <button key={f} onClick={() => setFilter(f)} className={filter === f ? 'active' : ''}>{f}{f === 'All visits' && <span>{visits.length}</span>}</button>)}
        </div>
        <div className="visit-list">
          {visible.map((visit, index) => <div className="visit-row" key={visit.id} style={{animationDelay:`${index * 55}ms`}}>
            <div className={`avatar ${visit.tone}`}>{visit.initials}</div>
            <div className="patient"><strong>{visit.patient}</strong><span>{visit.id} · {visit.reason}</span></div>
            <div className="time"><strong>{visit.time}</strong><span>{visit.wait}</span></div>
            <span className={statusClass[visit.status]}><i />{visit.status}</span>
            <button className="row-open" onClick={() => onOpenDetail(visit.id)}>Open</button>
          </div>)}
          {!visible.length && <div className="empty"><Icon name="check" /><strong>Queue clear</strong><span>No visits match this status.</span></div>}
        </div>
      </article>

      <aside className="side-stack">
        <article className="panel timeline-panel">
          <div className="panel-head compact"><div><h2>Today’s flow</h2><p>Live activity</p></div><span className="live"><i /> Live</span></div>
          <div className="timeline">
            {recentLogs.length ? recentLogs.map((log, i) => {
              const tone = logTone(String(log.action_type || ''))
              return <div key={log.log_id ?? i}><span className={`timeline-icon ${tone.cls}`}><Icon name={tone.icon} size={15} /></span><p><strong>{String(log.action_type || 'Activity').replaceAll('_', ' ').toLowerCase().replace(/\b\w/g, (c: string) => c.toUpperCase())}</strong><small>{log.description || '—'}</small><time>{ago(log.log_time)}</time></p></div>
            }) : <div className="empty" style={{height: 'auto', padding: '30px 0'}}><Icon name="activity" /><strong>No activity yet</strong><span>Actions will appear here in real time.</span></div>}
          </div>
        </article>
      </aside>
    </section>
  </>
}

function Patients({ onToast, onOpenDetail }: { onToast: (message: string) => void; onOpenDetail: (id: string) => void }) {
  const [checkingIn, setCheckingIn] = useState<any>(null)
  const [deleting, setDeleting] = useState<any>(null)
  const [managing, setManaging] = useState<number | null>(null)
  const [version, setVersion] = useState(0)
  const [search, setSearch] = useState('')
  const [modal, setModal] = useState(false)
  const [editModal, setEditModal] = useState(false)
  const [editingPatient, setEditingPatient] = useState<any>(null)
  const [records, setRecords] = useState<any[]>([])
  const [tick, setTick] = useState(0)
  useAutoRefresh(() => setTick(t => t + 1))
  const lastQuery = useRef('')
  useEffect(() => {
    let stale = false // an older reply must never bring back a deleted or outdated row
    const query = `${search}|${version}`
    const background = lastQuery.current === query
    const timer = setTimeout(() => {
      fetch(`/api/patients?q=${encodeURIComponent(search)}`, { credentials: 'include' })
        .then(response => response.ok ? response.json() : Promise.reject())
        .then(data => { if (!stale) { lastQuery.current = query; setRecords(data) } })
        .catch(() => { if (!stale && !background) onToast('Could not load patient records') })
    }, background ? 0 : 250)
    return () => { stale = true; clearTimeout(timer) }
  }, [search, version, tick])
  const patients = records.map(patient => [
    `${patient.first_name} ${patient.last_name}`,
    `PT-${String(patient.patient_id).padStart(5, '0')}`,
    `${String(patient.sex || '').toLowerCase().replace(/^./, (char: string) => char.toUpperCase())} · ${patient.birth_date || '—'}`,
    patient.contact_no || '—',
    patient.active_visit ? 'Active visit' : 'No active visit',
    patient.patient_id,
  ])
  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    try {
      const response = await fetch('/api/patients', {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ firstName: form.get('firstName'), lastName: form.get('lastName'), birthDate: form.get('birthDate'), sex: form.get('sex'), contact: form.get('contact'), address: form.get('address') }),
      })
      const result = await response.json()
      if (!response.ok) throw new Error(result.error || 'Patient could not be saved.')
      setRecords(items => [...items, result].sort((a, b) => String(a.last_name).localeCompare(String(b.last_name))))
      setModal(false)
      announceChange()
      onToast('Patient record created successfully')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Patient could not be saved.') }
  }
  async function update(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (!editingPatient) return
    const form = new FormData(e.currentTarget)
    try {
      const response = await fetch(`/api/patients/${editingPatient.patient_id}`, {
        method: 'PATCH', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ firstName: form.get('firstName'), lastName: form.get('lastName'), birthDate: form.get('birthDate'), sex: form.get('sex'), contact: form.get('contact'), address: form.get('address') }),
      })
      const result = await response.json()
      if (!response.ok) throw new Error(result.error || 'Patient could not be updated.')
      setRecords(items => items.map(p => p.patient_id === editingPatient.patient_id ? result : p).sort((a, b) => String(a.last_name).localeCompare(String(b.last_name))))
      setEditModal(false)
      setEditingPatient(null)
      announceChange()
      onToast('Patient record updated successfully')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Patient could not be updated.') }
  }
  return <section className="generic-page">
    <header className="page-heading"><div><p className="eyebrow">Patient records</p><h1>Patients</h1><p>Search, review, and manage patient information.</p></div><button className="primary" onClick={() => setModal(true)}><Icon name="plus" size={18}/> New patient</button></header>
    <article className="panel">
      <div className="table-toolbar"><label className="search"><Icon name="search" size={18}/><input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search by name or patient ID..." /></label><button className="secondary">All patients <Icon name="chevron" size={14}/></button></div>
      <div className="data-table"><div className="table-row table-head"><span>Patient</span><span>Patient ID</span><span>Details</span><span>Contact</span><span>Status</span><span>Actions</span></div>
      {patients.map((p,i) => <div className="table-row" key={p[1]} style={{animationDelay:`${i*45}ms`}}><span className="person-cell"><i className={`avatar ${['mint','blue','lilac','peach'][i%4]}`}>{p[0].split(' ').map(n=>n[0]).join('')}</i><strong>{p[0]}</strong></span><span>{p[1]}</span><span>{p[2]}</span><span>{p[3]}</span><span><b className={p[4].startsWith('Active')?'status ready':'status complete'}><i/>{p[4]}</b></span><span>{records[i]?.active_visit_id && <button className="row-open" onClick={() => setManaging(records[i].active_visit_id)}>Manage visit</button>}{records[i] && !records[i].active_visit && <button className="row-open row-checkin" onClick={() => setCheckingIn(records[i])}>Check in</button>}<button className="row-open" onClick={() => { setEditingPatient(records.find(r => r.patient_id === p[5])); setEditModal(true); }}>Edit</button> <button className="secondary" style={{marginLeft: 8}} onClick={() => setDeleting(records.find(r => r.patient_id === p[5]))}>Delete</button></span></div>)}</div>
    </article>
    {managing !== null && <VisitModal visitId={managing} onClose={() => setManaging(null)} onChanged={() => setVersion(v => v + 1)} onOpenDetail={() => onOpenDetail(`VT-${managing}`)}/>}
    {deleting && <DeletePatientModal patient={records.find(r => r.patient_id === deleting.patient_id) || deleting} onClose={() => setDeleting(null)}
      onManage={visitId => { setDeleting(null); setManaging(visitId) }}
      onDeleted={() => { setRecords(items => items.filter(p => p.patient_id !== deleting.patient_id)); setDeleting(null); announceChange(); onToast('Patient deleted') }}/>}
    {checkingIn && <CheckInModal patient={checkingIn} onClose={() => setCheckingIn(null)} onDone={visitId => { setCheckingIn(null); setVersion(v => v + 1); setManaging(visitId) }}/>}
    {modal && createPortal(<div className="modal-wrap" onMouseDown={() => setModal(false)}><form className="modal" onSubmit={save} onMouseDown={e=>e.stopPropagation()}><button type="button" className="modal-close" onClick={()=>setModal(false)}><Icon name="x"/></button><div className="modal-symbol"><Icon name="people"/></div><h2>Add a new patient</h2><p>Create a patient record. You can check them in after saving.</p><div className="form-grid"><label>First name<input name="firstName" required placeholder="First name" maxLength={60}/></label><label>Last name<input name="lastName" required placeholder="Last name" maxLength={60}/></label><label>Birth date<input name="birthDate" required type="date"/></label><label>Sex<select name="sex"><option value="FEMALE">Female</option><option value="MALE">Male</option></select></label><label className="full">Contact number<input name="contact" required placeholder="+63" maxLength={30}/></label><label className="full">Address<input name="address" required placeholder="Complete address" maxLength={255}/></label></div><div className="modal-actions"><button type="button" className="secondary" onClick={()=>setModal(false)}>Cancel</button><button className="primary">Save patient</button></div></form></div>, document.body)}
    {editModal && editingPatient && createPortal(<div className="modal-wrap" onMouseDown={() => { setEditModal(false); setEditingPatient(null); }}><form className="modal" onSubmit={update} onMouseDown={e=>e.stopPropagation()}><button type="button" className="modal-close" onClick={()=>{ setEditModal(false); setEditingPatient(null); }}><Icon name="x"/></button><div className="modal-symbol"><Icon name="people"/></div><h2>Edit patient</h2><p>Update patient information.</p><div className="form-grid"><label>First name<input name="firstName" defaultValue={editingPatient.first_name} required placeholder="First name" maxLength={60}/></label><label>Last name<input name="lastName" defaultValue={editingPatient.last_name} required placeholder="Last name" maxLength={60}/></label><label>Birth date<input name="birthDate" defaultValue={editingPatient.birth_date} required type="date"/></label><label>Sex<select name="sex" defaultValue={editingPatient.sex}><option value="FEMALE">Female</option><option value="MALE">Male</option></select></label><label className="full">Contact number<input name="contact" defaultValue={editingPatient.contact_no} required placeholder="+63" maxLength={30}/></label><label className="full">Address<input name="address" defaultValue={editingPatient.address} required placeholder="Complete address" maxLength={255}/></label></div><div className="modal-actions"><button type="button" className="secondary" onClick={()=>{ setEditModal(false); setEditingPatient(null); }}>Cancel</button><button className="primary">Update patient</button></div></form></div>, document.body)}
  </section>
}

type CatalogRecord = {
  id: number
  name: string
  description?: string
  type?: string
  value: number
  active: boolean
}

function CatalogPage({ page, onToast }: { page: 'Procedures' | 'Discounts'; onToast: (message: string) => void }) {
  const procedures = page === 'Procedures'
  const [records, setRecords] = useState<CatalogRecord[]>(procedures ? [
    { id: 1, name: 'Consultation', description: 'General consultation', value: 300, active: true },
    { id: 2, name: 'Blood Test', description: 'Complete blood count', value: 450, active: true },
  ] : [
    { id: 1, name: 'Senior Citizen', type: 'PERCENTAGE', value: 20, active: true },
    { id: 2, name: 'PWD', type: 'PERCENTAGE', value: 20, active: true },
  ])
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [type, setType] = useState('PERCENTAGE')
  const [value, setValue] = useState('')

  useEffect(() => {
    fetch(`/api/${page.toLowerCase()}`, { credentials: 'include' })
      .then(response => response.ok ? response.json() : Promise.reject())
      .then((rows: any[]) => setRecords(rows.map(row => procedures ? {
        id: Number(row.procedure_id), name: row.procedure_name, description: row.description || '', value: Number(row.price), active: row.is_active === true || Number(row.is_active) === 1,
      } : {
        id: Number(row.discount_id), name: row.discount_name, type: row.discount_type, value: Number(row.discount_value), active: row.is_active === true || Number(row.is_active) === 1,
      })))
      .catch(() => onToast(`Could not load ${page.toLowerCase()}`))
  }, [page])

  async function add(e: FormEvent) {
    e.preventDefault()
    const amount = Number(value)
    if (!name.trim() || !Number.isFinite(amount) || amount <= 0) return
    try {
      const response = await fetch(`/api/${page.toLowerCase()}`, {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(procedures ? { name: name.trim(), description: description.trim(), price: amount } : { name: name.trim(), type, value: amount }),
      })
      const result = await response.json()
      if (!response.ok) throw new Error(result.error || 'Save failed.')
      setRecords(items => [...items, { id: Number(result.id), name: name.trim(), description: procedures ? description.trim() : undefined, type: procedures ? undefined : type, value: amount, active: true }])
      setName(''); setDescription(''); setValue('')
      onToast(`${procedures ? 'Procedure' : 'Discount'} added`)
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Save failed') }
  }

  async function toggle(id: number) {
    try {
      const response = await fetch(`/api/${page.toLowerCase()}/${id}/toggle`, { method: 'PATCH', credentials: 'include' })
      if (!response.ok) throw new Error()
      setRecords(items => items.map(item => item.id === id ? { ...item, active: !item.active } : item))
      onToast(`${procedures ? 'Procedure' : 'Discount'} status updated`)
    } catch { onToast('Status update failed') }
  }

  return <section className="generic-page">
    <header className="page-heading"><div><p className="eyebrow">Admito workspace</p><h1>{page}</h1><p>{procedures ? 'Manage procedure descriptions, pricing, and availability.' : 'Manage percentage and fixed-amount discounts.'}</p></div></header>
    <article className="panel catalog-form">
      <div className="panel-head"><div><h2>Add {procedures ? 'procedure' : 'discount'}</h2><p>Enter the same information used by the original Admito form.</p></div></div>
      <form onSubmit={add}>
        <label>Name<input value={name} onChange={e => setName(e.target.value)} required maxLength={procedures ? 100 : 50}/></label>
        {procedures ? <label>Description<input value={description} onChange={e => setDescription(e.target.value)} maxLength={255}/></label> : <label>Type<select value={type} onChange={e => setType(e.target.value)}><option value="PERCENTAGE">Percentage</option><option value="FIXED">Fixed amount</option></select></label>}
        <label>{procedures ? 'Price' : 'Value'}<input type="number" min="0.01" step="0.01" value={value} onChange={e => setValue(e.target.value)} required/></label>
        <button className="primary"><Icon name="plus" size={17}/> Add</button>
      </form>
    </article>
    <article className="panel catalog-list">
      <div className="data-table">
        <div className="catalog-row catalog-head"><span>Name</span>{procedures && <span>Description</span>}<span>{procedures ? 'Price' : 'Type / value'}</span><span>Status</span><span>Action</span></div>
        {records.map(record => <div className="catalog-row" key={record.id}><strong>{record.name}</strong>{procedures && <span>{record.description || '—'}</span>}<span>{procedures ? `₱${record.value.toFixed(2)}` : `${record.type === 'PERCENTAGE' ? `${record.value}%` : `₱${record.value.toFixed(2)}`}`}</span><span className={record.active ? 'status ready' : 'status complete'}><i/>{record.active ? 'Active' : 'Inactive'}</span><button className="secondary" onClick={() => toggle(record.id)}>{record.active ? 'Deactivate' : 'Activate'}</button></div>)}
      </div>
    </article>
  </section>
}


function VisitsPage({ onToast, onOpenDetail, onNavigate }: { onToast: (message: string) => void; onOpenDetail: (id: string) => void; onNavigate: (page: string) => void }) {
  const [status, setStatus] = useState('')
  const [visits, setVisits] = useState<any[]>([])
  const [managing, setManaging] = useState<number | null>(null)
  const [version, setVersion] = useState(0)
  const [tick, setTick] = useState(0)
  useAutoRefresh(() => setTick(t => t + 1))
  useEffect(() => {
    let stale = false
    fetch(`/api/visits?status=${encodeURIComponent(status)}`, { credentials: 'include' })
      .then(async response => { const data = await response.json(); if (!response.ok) throw new Error(data.error); return data })
      .then(data => { if (!stale) setVisits(data) }).catch(reason => { if (!stale && !tick) onToast(reason instanceof Error ? reason.message : 'Could not load visits') })
    return () => { stale = true }
  }, [status, version, tick])
  const label = (value: unknown) => String(value || '').replaceAll('_', ' ').toLowerCase().replace(/^\w/, char => char.toUpperCase())
  return <section className="generic-page"><header className="page-heading"><div><p className="eyebrow">Visit tracking</p><h1>Visits</h1><p>Track every patient visit from check-in to discharge.</p></div></header><article className="panel"><div className="table-toolbar"><label>Status<select value={status} onChange={e => setStatus(e.target.value)}><option value="">All statuses</option><option value="WAITING">Waiting</option><option value="BEING_ATTENDED">Being attended</option><option value="READY_FOR_DISCHARGE">Ready for discharge</option><option value="CHECKED_OUT">Checked out</option></select></label></div><div className="data-table"><div className="visit-table-row table-head"><span>Visit</span><span>Patient</span><span>Reason</span><span>Status</span><span>Checked in</span><span>Action</span></div>{visits.map(visit => <div className="visit-table-row" key={visit.visit_id}><strong>#{visit.visit_id}</strong><span>{visit.first_name} {visit.last_name}</span><span>{visit.reason_for_visit}</span><span className={statusClass[label(visit.status)] || 'status complete'}><i/>{label(visit.status)}</span><span>{visit.check_in_time ? new Date(visit.check_in_time).toLocaleString() : '—'}</span><span className="row-actions">{visit.status === 'CHECKED_OUT' ? <PrintReceipt visitId={visit.visit_id} bare className="row-open staff-print" onError={onToast}/> : <button className="row-open" onClick={() => setManaging(visit.visit_id)}>Manage</button>}<button className="row-open" onClick={() => onOpenDetail(`VT-${visit.visit_id}`)}>Open</button></span></div>)}</div>{!visits.length && <div className="visits-empty"><strong>{status ? 'No visits with this status' : 'No visits yet'}</strong><p>A visit starts when a patient is checked in. Status and check-out options appear after that.</p><button className="primary" onClick={() => onNavigate('Patients')}>Check in a patient</button></div>}</article>{managing !== null && <VisitModal visitId={managing} onClose={() => setManaging(null)} onChanged={() => setVersion(v => v + 1)} onOpenDetail={() => onOpenDetail(`VT-${managing}`)}/>}</section>
}

function AccountsPage({ onToast, username, onNavigate }: { onToast: (message: string) => void; username: string; onNavigate: (page: string) => void }) {
  const [accounts, setAccounts] = useState<any[]>([])
  const [busy, setBusy] = useState(0)
  const [temp, setTemp] = useState<{ name: string; password: string } | null>(null)
  async function call(path: string, method = 'GET', body?: unknown) {
    const response = await fetch(path, { method, credentials: 'include', headers: body ? { 'Content-Type': 'application/json' } : undefined, body: body ? JSON.stringify(body) : undefined })
    const data = await response.json().catch(() => ({}))
    if (!response.ok) throw new Error(data.error || 'The request failed.')
    return data
  }
  const load = async () => { try { setAccounts(await call('/api/accounts')) } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not load staff accounts') } }
  useEffect(() => { load() }, [])
  async function create(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget); const formElement = e.currentTarget
    try {
      const data = await call('/api/accounts', 'POST', { username: form.get('username'), password: form.get('password') })
      setAccounts(items => [...items, data]); formElement.reset(); onToast('Staff account added')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Account could not be created.') }
  }
  async function resetPassword(account: any) {
    if (!window.confirm(`Reset the password for ${account.username}? They will need a new temporary password to sign in.`)) return
    setBusy(account.account_id)
    try { const data = await call(`/api/accounts/${account.account_id}/reset`, 'POST'); setTemp({ name: account.username, password: data.tempPassword }); await load() }
    catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not reset the password.') }
    finally { setBusy(0) }
  }
  async function setActive(account: any, active: boolean) {
    if (!active && !window.confirm(`Deactivate ${account.username}? They will be signed out and unable to log in until reactivated.`)) return
    setBusy(account.account_id)
    try { await call(`/api/accounts/${account.account_id}/active`, 'POST', { active }); await load(); onToast(active ? 'Account reactivated' : 'Account deactivated') }
    catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not update the account.') }
    finally { setBusy(0) }
  }
  return <section className="generic-page"><header className="page-heading"><div><p className="eyebrow">Access management</p><h1>Staff accounts</h1><p>Add and manage the people who can sign in to the administrator workspace. Patients register themselves, so they are not listed here.</p></div></header>
    <article className="panel catalog-form"><div className="panel-head"><div><h2>Add a staff member</h2></div></div><form onSubmit={create}><label>Username<input name="username" required maxLength={50} placeholder="e.g. frontdesk01" autoComplete="off"/></label><label>Temporary password<input name="password" type="password" required minLength={6} placeholder="Min. 6 characters" autoComplete="new-password"/></label><label>Role<input value="Administrator" disabled readOnly/></label><button className="primary"><Icon name="plus" size={17}/> Add staff</button></form><p className="staff-hint">They will be asked to choose their own password the first time they sign in.</p></article>
    {temp && <div className="staff-banner" role="status"><div><strong>Temporary password for {temp.name}</strong><p>Share it with them now. It is shown only once.</p></div><code>{temp.password}</code><button className="secondary" onClick={() => { navigator.clipboard?.writeText(temp.password).then(() => onToast('Copied'), () => undefined) }}>Copy</button><button className="secondary" onClick={() => setTemp(null)}>Done</button></div>}
    <article className="panel catalog-list"><div className="account-row staff-row catalog-head"><span>Username</span><span>Status</span><span>Added</span><span>Actions</span></div>{accounts.map(account => { const active = !!account.is_active; const you = account.username === username; return <div className="account-row staff-row" key={account.account_id}><strong>{account.username}{you && <small className="staff-you"> (you)</small>}</strong><span><b className={`staff-chip ${active ? 'on' : 'off'}`}>{active ? (account.must_change_password ? 'Awaiting first sign-in' : 'Active') : 'Deactivated'}</b></span><span>{account.created_at ? new Date(account.created_at).toLocaleDateString('en-US', { month: 'short', day: '2-digit', year: 'numeric' }) : '—'}</span><span className="staff-actions">{you ? <button className="secondary" onClick={() => onNavigate('My profile')}>Change in My profile</button> : active ? <><button className="secondary" disabled={busy === account.account_id} onClick={() => resetPassword(account)}>Reset password</button><button className="secondary staff-danger" disabled={busy === account.account_id} onClick={() => setActive(account, false)}>Deactivate</button></> : <button className="secondary" disabled={busy === account.account_id} onClick={() => setActive(account, true)}>Reactivate</button>}</span></div> })}</article>
    <p className="staff-hint">You cannot deactivate your own account, and at least one active administrator must always remain.</p></section>
}

function LogsPage({ onToast }: { onToast: (message: string) => void }) {
  const [logs, setLogs] = useState<any[]>([])
  useEffect(() => { fetch('/api/logs', { credentials: 'include' }).then(async response => { const data = await response.json(); if (!response.ok) throw new Error(data.error); return data }).then(setLogs).catch(reason => onToast(reason instanceof Error ? reason.message : 'Could not load logs')) }, [])
  return <section className="generic-page"><header className="page-heading"><div><p className="eyebrow">System records</p><h1>Activity logs</h1><p>Review recent actions recorded by Admito.</p></div></header><article className="panel"><div className="log-row table-head"><span>Time</span><span>Account</span><span>Action</span><span>Details</span></div>{logs.map(log => <div className="log-row" key={log.log_id}><span>{log.log_time ? new Date(log.log_time).toLocaleString() : '—'}</span><strong>{log.username || 'System'}</strong><span>{log.action_type}</span><span>{log.description}</span></div>)}</article></section>
}

function VisitDetailPage({ visitId, onToast, onBack }: { visitId: string; onToast: (message: string) => void; onBack: () => void }) {
  const [visit, setVisit] = useState<any>(null)
  const [procedures, setProcedures] = useState<any[]>([])
  const [payments, setPayments] = useState<any[]>([])
  const [proceduresList, setProceduresList] = useState<any[]>([])
  const [discountsList, setDiscountsList] = useState<any[]>([])
  const [loading, setLoading] = useState(true)
  const [addingProc, setAddingProc] = useState(false)
  const [newProcId, setNewProcId] = useState('')
  const [newProcQty, setNewProcQty] = useState('1')
  const [showAddProc, setShowAddProc] = useState(false)
  const [newDiscountId, setNewDiscountId] = useState('')

  const money = (value: unknown) => Number(value || 0).toLocaleString('en-PH', { style: 'currency', currency: 'PHP' })
  const statusLabel = (value: unknown) => String(value || '').toLowerCase().split('_').map(word => word.charAt(0).toUpperCase() + word.slice(1)).join(' ')

  async function loadAll() {
    try {
      const [visitRes, procRes, payRes, procListRes, discListRes] = await Promise.all([
        fetch(`/api/visits/${visitId}`, { credentials: 'include' }),
        fetch(`/api/visits/${visitId}/procedures`, { credentials: 'include' }),
        fetch(`/api/visits/${visitId}/payments`, { credentials: 'include' }),
        fetch('/api/procedures', { credentials: 'include' }),
        fetch('/api/discounts', { credentials: 'include' }),
      ])
      if (!visitRes.ok) throw new Error((await visitRes.json()).error || 'Could not load visit')
      if (!procRes.ok) throw new Error((await procRes.json()).error || 'Could not load procedures')
      if (!payRes.ok) throw new Error((await payRes.json()).error || 'Could not load payments')
      if (!procListRes.ok) throw new Error((await procListRes.json()).error || 'Could not load procedures list')
      if (!discListRes.ok) throw new Error((await discListRes.json()).error || 'Could not load discounts list')

      const visitData = await visitRes.json()
      const procData = await procRes.json()
      const payData = await payRes.json()
      const procListData = await procListRes.json()
      const discListData = await discListRes.json()

      setVisit(visitData)
      setProcedures(procData)
      setPayments(payData)
      setProceduresList(procListData.filter((p: any) => p.is_active === true || p.is_active === 1))
      setDiscountsList(discListData.filter((d: any) => d.is_active === true || d.is_active === 1))
    } catch (reason) {
      onToast(reason instanceof Error ? reason.message : 'Could not load visit details.')
    } finally { setLoading(false) }
  }

  useEffect(() => { loadAll() }, [visitId])
  useAutoRefresh(() => { loadAll() }, 3000)   // a payment the patient submits shows up here without leaving the page

  async function updateStatus(newStatus: string) {
    try {
      const res = await fetch(`/api/visits/${visitId}/status`, {
        method: 'PATCH', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ status: newStatus }),
      })
      if (!res.ok) throw new Error((await res.json()).error || 'Status update failed')
      await loadAll()
      onToast('Visit status updated')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Status update failed') }
  }

  async function addProcedure() {
    if (!newProcId || !newProcQty) return
    const listed = procedures.find((p: any) => String(p.procedure_id) === String(newProcId))
    if (listed && !confirm(`${listed.procedure_name} is already on this bill. Adding it again will charge the patient again. Add it anyway?`)) return
    setAddingProc(true)
    try {
      const res = await fetch(`/api/visits/${visitId}/procedures`, {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ procedure_id: newProcId, quantity: parseInt(newProcQty) }),
      })
      if (!res.ok) throw new Error((await res.json()).error || 'Could not add procedure')
      setNewProcId(''); setNewProcQty('1'); setShowAddProc(false)
      await loadAll()
      onToast('Procedure added')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not add procedure') }
    finally { setAddingProc(false) }
  }

  async function removeProcedure(vpId: number) {
    if (!confirm('Remove this charge?')) return
    try {
      const res = await fetch(`/api/visits/${visitId}/procedures/${vpId}`, {
        method: 'DELETE', credentials: 'include',
      })
      if (!res.ok) throw new Error((await res.json()).error || 'Could not remove procedure')
      await loadAll()
      onToast('Procedure removed')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not remove procedure') }
  }

  async function applyDiscount() {
    try {
      const res = await fetch(`/api/visits/${visitId}/discount`, {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ discount_id: newDiscountId || null }),
      })
      if (!res.ok) throw new Error((await res.json()).error || 'Could not apply discount')
      setNewDiscountId('')
      await loadAll()
      onToast('Discount updated')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not apply discount') }
  }

  async function confirmPayment(pid: number) {
    if (!confirm('Accept this cash payment?')) return
    try {
      const res = await fetch(`/api/payments/${pid}/confirm`, { method: 'POST', credentials: 'include' })
      if (!res.ok) throw new Error((await res.json()).error || 'Could not confirm payment')
      await loadAll()
      onToast('Payment confirmed')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not confirm payment') }
  }

  async function failPayment(pid: number) {
    if (!confirm('Reject this cash payment?')) return
    try {
      const res = await fetch(`/api/payments/${pid}/fail`, { method: 'POST', credentials: 'include' })
      if (!res.ok) throw new Error((await res.json()).error || 'Could not fail payment')
      await loadAll()
      onToast('Payment rejected')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not fail payment') }
  }

  async function refundPayment(pid: number) {
    const amount = prompt('Refund amount:')
    const reason = prompt('Reason for refund:')
    if (!amount || !reason) return
    try {
      const res = await fetch(`/api/payments/${pid}/refund`, {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refund_amount: amount, reason }),
      })
      if (!res.ok) throw new Error((await res.json()).error || 'Could not refund payment')
      await loadAll()
      onToast('Refund recorded')
    } catch (reason) { onToast(reason instanceof Error ? reason.message : 'Could not refund payment') }
  }

  if (loading) return <PageSkeleton />
  if (!visit) return <div className="generic-page"><header className="page-heading"><h1>Visit not found</h1></header></div>

  const balance = Number(visit.balance || 0)
  const status = String(visit.status || '').replaceAll('_', ' ').toLowerCase().replace(/^\w/, c => c.toUpperCase())
  const isCheckedOut = visit.status === 'CHECKED_OUT'

  return <section className="generic-page">
    <header className="page-heading">
      <div>
        <p className="eyebrow">Visit tracking</p>
        <h1>Visit #{visit.visit_id}</h1>
        <p>{visit.first_name} {visit.last_name} · {visit.reason_for_visit}</p>
      </div>
      <div style={{display: 'flex', gap: 10, flexWrap: 'wrap'}}>
        <button className="secondary" onClick={onBack}><Icon name="arrow" size={16}/> Back to visits</button>
        {isCheckedOut && <PrintReceipt visitId={visit.visit_id} bare />}
      </div>
    </header>

    <article className="panel">
      <div className="panel-head">
        <div>
          <h2>Visit Details</h2>
          <p>Status: <span className={statusClass[status] || 'status complete'}><i/>{status}</span> · Checked in: {visit.check_in_time ? new Date(visit.check_in_time).toLocaleString() : '—'} · Checked out: {visit.check_out_time ? new Date(visit.check_out_time).toLocaleString() : '—'}</p>
        </div>
      </div>

      <VisitControls visit={visit} onChanged={loadAll} hidePrint/>

      <div className="data-table">
        <div className={`catalog-row catalog-head ${isCheckedOut ? 'no-action' : ''}`}><span>Procedure</span><span>Qty</span><span>Unit Price</span><span>Amount</span>{!isCheckedOut && <span>Action</span>}</div>
        {procedures.map((proc: any) => (
          <div className={`catalog-row ${isCheckedOut ? 'no-action' : ''}`} key={proc.visit_procedure_id}>
            <strong>{proc.procedure_name}</strong>
            <span>{proc.quantity}</span>
            <span>{money(proc.unit_price)}</span>
            <span>{money(Number(proc.unit_price) * Number(proc.quantity))}</span>
            {!isCheckedOut && <span><button className="secondary" onClick={() => removeProcedure(proc.visit_procedure_id)}>Remove</button></span>}
          </div>
        ))}
        {!procedures.length && <div className="catalog-row"><span colSpan={5}>No procedures added yet.</span></div>}
      </div>

      {!isCheckedOut && !showAddProc && (
        <div style={{padding: '20px 20px 0'}}>
          <button type="button" className="secondary" onClick={() => setShowAddProc(true)}>+ Add additional service (optional)</button>
        </div>
      )}

      {!isCheckedOut && showAddProc && (
        <form onSubmit={e => { e.preventDefault(); addProcedure() }} className="catalog-form" style={{marginTop: 20}}>
          <div className="panel-head"><div><h2>Add additional service</h2><p>Optional. Use this only for services added after check-in.</p></div></div>
          <div style={{display: 'flex', gap: 12, flexWrap: 'wrap', alignItems: 'end', padding: '0 20px 20px'}}>
            <label style={{fontSize: 14, fontWeight: 700, color: '#4b6661'}}>
              Procedure<select value={newProcId} onChange={e => setNewProcId(e.target.value)} style={{width: '100%', height: 42, marginTop: 7, padding: '0 11px', border: '1px solid #d8e3e0', borderRadius: 8, fontSize: 14, background: 'white'}}>
                <option value="">Select procedure</option>
                {proceduresList.map((p: any) => <option key={p.procedure_id} value={p.procedure_id}>{p.procedure_name} - {money(p.price)}</option>)}
              </select>
            </label>
            <label style={{fontSize: 14, fontWeight: 700, color: '#4b6661'}}>
              Qty<input type="number" min="1" value={newProcQty} onChange={e => setNewProcQty(e.target.value)} style={{width: '80px', height: 42, marginTop: 7, padding: '0 11px', border: '1px solid #d8e3e0', borderRadius: 8, fontSize: 14, background: 'white'}}/>
            </label>
            <button className="primary" disabled={addingProc || !newProcId}>{addingProc ? 'Adding...' : 'Add'}</button>
            <button type="button" className="secondary" disabled={addingProc} onClick={() => { setShowAddProc(false); setNewProcId(''); setNewProcQty('1') }}>Cancel</button>
          </div>
        </form>
      )}

      <div className="bill-totals">
        <div><span>Subtotal</span><b>{money(visit.subtotal)}</b></div>
        <div><span>Discount</span><b>-{money(visit.discount)}</b></div>
        <div className="big"><span>Total due</span><b>{money(visit.total)}</b></div>
        <div><span>Paid</span><b>{money(visit.paid)}</b></div>
        <div className="big" style={{color: balance > 0 ? '#e46f58' : '#2a8a4a'}}><span>Balance</span><b>{money(balance)}</b></div>
        <div><span>Bill</span><span className={visit.bill_status === 'PAID' ? 'status ready' : 'status waiting'}><i/>{visit.bill_status}</span></div>
      </div>

      {!isCheckedOut && (
        <form onSubmit={e => { e.preventDefault(); applyDiscount() }} style={{padding: '0 20px 20px', display: 'flex', gap: 12, flexWrap: 'wrap', alignItems: 'end'}}>
          <label style={{fontSize: 14, fontWeight: 700, color: '#4b6661'}}>
            Discount<select value={newDiscountId} onChange={e => setNewDiscountId(e.target.value)} style={{width: '100%', height: 42, marginTop: 7, padding: '0 11px', border: '1px solid #d8e3e0', borderRadius: 8, fontSize: 14, background: 'white'}}>
              <option value="">No discount</option>
              {discountsList.map((d: any) => <option key={d.discount_id} value={d.discount_id}>{d.discount_name} ({d.discount_type === 'PERCENTAGE' ? d.discount_value + '%' : money(d.discount_value)})</option>)}
            </select>
          </label>
          <button className="primary">Apply</button>
        </form>
      )}

      <div className="panel" style={{marginTop: 20}}>
        <div className="panel-head"><h2>Payments</h2></div>
        <div className="data-table">
          <div className="visit-table-row table-head"><span>No.</span><span>Method</span><span>Ref.</span><span>Amount</span><span>Status</span><span>Date</span><span>Actions</span></div>
          {payments.map((pay: any) => (
            <div className="visit-table-row" key={pay.payment_id}>
              <strong>#{pay.payment_id}</strong>
              <span>{pay.method_name}</span>
              <span>{pay.reference_no}</span>
              <span>{money(pay.amount_paid)}</span>
              <span className={statusClass[pay.payment_status?.replace('_', ' ')] || 'status complete'}><i/>{statusLabel(pay.payment_status)}</span>
              <span>{pay.payment_date ? new Date(pay.payment_date).toLocaleString() : '—'}</span>
              <span>
                {pay.payment_status === 'PENDING' && (
                  <>
                    <button className="secondary" style={{marginRight: 5}} onClick={() => confirmPayment(pay.payment_id)}>Accept</button>
                    <button className="secondary red" onClick={() => failPayment(pay.payment_id)}>Reject</button>
                  </>
                )}
                {pay.payment_status === 'CONFIRMED' && Number(pay.refunded) > 0 && <span className="muted">Refunded: {money(pay.refunded)}</span>}
                {pay.payment_status === 'CONFIRMED' && (
                  <button className="secondary red" onClick={() => refundPayment(pay.payment_id)}>Refund</button>
                )}
              </span>
            </div>
          ))}
          {!payments.length && <div className="visit-table-row"><span colSpan={7}>No payments yet.</span></div>}
        </div>
      </div>
      {isCheckedOut && <p className="staff-hint" style={{padding: '0 20px 20px'}}>Changes to a checked-out visit are limited to refunds. Charges, discounts and status are locked.</p>}
    </article>
  </section>
}

function PlaceholderPage({ page }: { page: string }) {
  const info: Record<string, [IconName,string]> = {
    Visits: ['calendar','Track every patient visit from check-in to discharge.'],
    Procedures: ['stethoscope','Manage procedures, descriptions, pricing, and availability.'],
    Discounts: ['card','Manage percentage and fixed-amount discounts.'],
    'Staff accounts': ['people','Add and manage administrator accounts.'],
    'Activity logs': ['file','A complete record of important actions across Admito.'],
  }
  const [icon, text] = info[page] ?? ['settings','Manage Admito preferences and account access.']
  return <section className="generic-page"><header className="page-heading"><div><p className="eyebrow">Admito workspace</p><h1>{page}</h1><p>{text}</p></div></header><article className="panel placeholder-panel"><span><Icon name={icon} size={30}/></span><h2>{page}</h2><p>Use this module to manage the corresponding records from the original Admito system.</p></article></section>
}

function PatientPortal({ username, onLogout }: { username: string; onLogout: () => void }) {
  const clinic = useClinicName()
  const [tab, setTab] = useState('Home')
  const me = useProfile(username)
  const shownName = me.profile?.displayName || username
  const [loading, setLoading] = useState(true)
  const [overview, setOverview] = useState<any>({ patient: {}, activeVisit: {} })
  const [history, setHistory] = useState<any[]>([])
  const [payModal, setPayModal] = useState(false)
  const [toast, setToast] = useState('')
  const patient = overview.patient || {}
  const visit = overview.activeVisit || {}
  const checkedIn = Boolean(visit.visit_id)
  const balance = Number(visit.balance || 0)
  const patientNav: { label: string; icon: IconName }[] = [
    { label: 'Home', icon: 'dashboard' }, { label: 'Check in', icon: 'clipboard' }, { label: 'My visits', icon: 'calendar' }, { label: 'My profile', icon: 'people' },
  ]
  const money = (value: unknown) => Number(value || 0).toLocaleString('en-PH', { style: 'currency', currency: 'PHP' })
  const statusLabel = (value: unknown) => String(value || '').toLowerCase().split('_').map(word => word.charAt(0).toUpperCase() + word.slice(1)).join(' ')

  async function loadData(quiet = false) {
    if (!quiet) setLoading(true)
    try {
      const [overviewResponse, historyResponse] = await Promise.all([
        fetch('/api/patient/overview', { credentials: 'include' }),
        fetch('/api/patient/history', { credentials: 'include' }),
      ])
      const overviewData = await overviewResponse.json()
      const historyData = await historyResponse.json()
      if (!overviewResponse.ok) throw new Error(overviewData.error || 'Could not load your visit.')
      if (!historyResponse.ok) throw new Error(historyData.error || 'Could not load visit history.')
      setOverview(overviewData)
      setHistory(historyData)
    } catch (reason) { if (!quiet) setToast(reason instanceof Error ? reason.message : 'Could not load patient records.') }
    finally { setLoading(false) }
  }

  useEffect(() => { loadData() }, [])
  const [procedures, setProcedures] = useState<any[]>([])
  useEffect(() => { fetch('/api/patient/procedures', { credentials: 'include' }).then(r => r.ok ? r.json() : []).then(setProcedures).catch(() => {}) }, [tab])
  useAutoRefresh(() => { loadData(true) })
  useEffect(() => { if (!toast) return; const timer = setTimeout(() => setToast(''), 4000); return () => clearTimeout(timer) }, [toast])

  function go(next: string) { setTab(next) }

  async function submitCheckin(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    try {
      const response = await fetch('/api/patient/checkin', {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ firstName: form.get('firstName'), lastName: form.get('lastName'), birthDate: form.get('birthDate'), sex: form.get('sex'), contact: form.get('contact'), address: form.get('address'), procedure_id: form.get('procedure_id') }),
      })
      const result = await response.json()
      if (!response.ok) throw new Error(result.error || 'Check-in failed.')
      setToast('You are checked in and added to the queue')
      setTab('Home')
      await loadData()
    } catch (reason) { setToast(reason instanceof Error ? reason.message : 'Check-in failed.') }
  }

  async function submitPayment(e: FormEvent) {
    e.preventDefault()
    try {
      const response = await fetch(`/api/patient/visits/${visit.visit_id}/pay`, {
        method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ amount: balance }),
      })
      const result = await response.json()
      if (!response.ok) throw new Error(result.error || 'Payment could not be submitted.')
      setPayModal(false)
      setToast('Cash payment submitted for confirmation')
      await loadData()
    } catch (reason) { setToast(reason instanceof Error ? reason.message : 'Payment could not be submitted.') }
  }

  return <div className={`patient-shell${tab === 'Check in' ? ' checkin-page' : ''}`}>
    <header className="patient-topbar">
      <button className="patient-brand" onClick={() => go('Home')}><span><Icon name="heart" size={19}/></span><strong>admito<em>.</em></strong></button>
      <nav>{patientNav.map(item => <button key={item.label} className={tab === item.label ? 'active' : ''} onClick={() => go(item.label)}><Icon name={item.icon} size={17}/>{item.label}</button>)}</nav>
      <div className="patient-user"><button className="me-open" onClick={() => go('My profile')} title="View and edit my profile"><span><AvatarContent profile={me.profile} name={username}/></span><p><strong>{shownName}</strong><small>Patient account</small></p></button><button className="patient-logout" onClick={onLogout} title="Log out"><Icon name="logout" size={18}/></button></div>
    </header>
    <main className="patient-main">
      {loading ? <PageSkeleton /> : tab === 'My profile' ? <ProfilePage profile={me.profile} error={me.error} reload={me.reload} onChange={saved => { me.setProfile(saved); setOverview((current: any) => current.patient?.patient_id && saved.phone ? { ...current, patient: { ...current.patient, contact_no: saved.phone } } : current) }}/> : tab === 'Home' ? <>
        <section className="patient-welcome"><div><p className="eyebrow">Patient portal</p><h1>Hello, {username}.</h1><p>Everything about your visit, all in one place.</p></div></section>
        {checkedIn ? <>
          <section className="current-visit-card">
            <div className="visit-accent"><Icon name="activity" size={25}/></div>
            <div className="current-visit-head"><div><span className="live-label"><i/> Visit in progress</span><h2>Visit #{visit.visit_id}</h2><p>{visit.reason_for_visit} · {statusLabel(visit.status)}</p></div></div>
            <div className="wait-note"><span><Icon name="clock" size={18}/></span><p><strong>Current status: {statusLabel(visit.status)}</strong><small>Updates from the clinic appear automatically.</small></p></div>
          </section>
          <PatientCheckout visit={visit} onDone={() => { setToast('You are checked out. Thank you!'); loadData() }}/>
          <section className="patient-columns"><article className="patient-panel bill-card">
            <div className="patient-panel-head"><div><span><Icon name="card" size={18}/></span><h2>Current bill</h2></div><b className={balance > 0 ? 'status waiting' : 'status ready'}><i/>{balance > 0 ? 'Payment due' : 'No balance'}</b></div>
            <div className="bill-total"><span>Balance due</span><strong>{money(balance)}</strong><small>Total bill: {money(visit.total)}</small></div>
            <div className="bill-lines">{(visit.procedures || []).length ? visit.procedures.map((item: any, index: number) => <p key={index}><span>{item.procedure_name} × {item.quantity}</span><b>{money(Number(item.unit_price) * Number(item.quantity))}</b></p>) : <p><span>No procedures added yet</span><b>{money(0)}</b></p>}<p className="total"><span>Total</span><b>{money(visit.total)}</b></p></div>
            {balance > 0 && <button className="pay-button" onClick={() => setPayModal(true)}>Submit cash payment <Icon name="arrow" size={16}/></button>}
            <p className="cash-note">Cash only · Hand payment to the cashier after submitting</p>
          </article></section>
        </> : <section className="no-visit"><span><Icon name="clipboard" size={28}/></span><div><h2>No active visit</h2><p>Check in online before arriving at the clinic.</p></div><button className="primary" onClick={() => go('Check in')}>Check in now <Icon name="arrow" size={16}/></button></section>}
      </> : tab === 'Check in' ? <section className="patient-form-page">
        <div className="patient-form-intro"><span><Icon name="clipboard" size={27}/></span><p className="eyebrow">Online check-in</p><h1>Tell us about your visit.</h1><p>Review your information before joining the queue.</p></div>
        {checkedIn ? <article className="already-checked"><span><Icon name="check" size={24}/></span><h2>You’re already checked in</h2><p>You have an active visit.</p><button className="primary" onClick={() => go('Home')}>Track my visit <Icon name="arrow" size={16}/></button></article> :
        <form className="checkin-form patient-panel" onSubmit={submitCheckin}><h2>Patient information</h2><p>All fields are saved when you check in for the first time.</p><div className="form-grid">
          <label>First name<input name="firstName" defaultValue={patient.first_name || ''} required maxLength={60}/></label><label>Last name<input name="lastName" defaultValue={patient.last_name || ''} required maxLength={60}/></label>
          <label>Birth date<input name="birthDate" type="date" defaultValue={patient.birth_date || ''} required/></label><label>Sex<select name="sex" defaultValue={patient.sex || 'FEMALE'}><option value="FEMALE">Female</option><option value="MALE">Male</option></select></label>
          <label>Contact number<input name="contact" defaultValue={patient.contact_no || ''} required maxLength={30}/></label><label>Address<input name="address" defaultValue={patient.address || ''} required maxLength={255}/></label>
          <label className="full">Procedure<select name="procedure_id" required defaultValue=""><option value="" disabled>Select a procedure</option>{procedures.map((item: any) => <option key={item.procedure_id} value={item.procedure_id}>{item.procedure_name}</option>)}</select></label></div><button className="primary">Join the patient queue <Icon name="arrow" size={16}/></button></form>}
      </section> : <section className="patient-history">
        <header><p className="eyebrow">Your records</p><h1>My visits</h1><p>Review your clinic visits and bills.</p></header>
        <div className="history-list">{history.length ? history.map((item: any) => <article key={item.visit_id}><div className={`history-symbol ${item.status !== 'CHECKED_OUT' ? 'active' : ''}`}><Icon name={item.status !== 'CHECKED_OUT' ? 'activity' : 'check'} size={18}/></div><div><span>{item.check_in_time ? new Date(item.check_in_time).toLocaleString() : '—'}</span><h2>{item.reason_for_visit}</h2><p>Visit #{item.visit_id}{clinic && ` · ${clinic}`}</p></div><b className={item.status !== 'CHECKED_OUT' ? 'status attending' : 'status complete'}><i/>{statusLabel(item.status)}</b><strong>{money(item.total)}</strong>{item.status === 'CHECKED_OUT' ? <button type="button" className="secondary" onClick={() => (window as any).admitoReceipt?.(item.visit_id)}>View receipt <Icon name="arrow" size={14}/></button> : <a className="secondary" href={`/visit/${item.visit_id}`}>View visit <Icon name="arrow" size={14}/></a>}</article>) : <div className="empty"><Icon name="calendar"/><strong>No visit history</strong><span>Your completed visits will appear here.</span></div>}</div>
      </section>}
    </main>
    <footer className="patient-footer"><div><strong>admito<span>.</span></strong><p>{clinic && `${clinic} · `}Your health, connected.</p></div></footer>
    {payModal && createPortal(<div className="modal-wrap" onMouseDown={() => setPayModal(false)}><form className="modal payment-modal" onSubmit={submitPayment} onMouseDown={e => e.stopPropagation()}><button type="button" className="modal-close" onClick={() => setPayModal(false)}><Icon name="x"/></button><div className="modal-symbol coral-symbol"><Icon name="card"/></div><h2>Submit cash payment</h2><p>Hand the cash to the clinic cashier after submitting.</p><div className="payment-summary"><span>Amount to pay</span><strong>{money(balance)}</strong><small>Visit #{visit.visit_id}</small></div><label className="confirm-check"><input type="checkbox" required/><span>I understand a receipt is available after the cashier confirms payment.</span></label><div className="modal-actions"><button type="button" className="secondary" onClick={() => setPayModal(false)}>Cancel</button><button className="primary">Submit payment</button></div></form></div>, document.body)}
    {toast && <div className="toast"><span><Icon name="check" size={16}/></span><div><strong>Admito</strong><p>{toast}</p></div><button onClick={() => setToast('')}><Icon name="x" size={17}/></button></div>}
  </div>
}

export default function App() {
  const clinic = useClinicName()
  const [booting, setBooting] = useState(true)
  const [role, setRole] = useState<'admin' | 'patient' | null>(null)
  const [accountName, setAccountName] = useState('')
  const [mustChange, setMustChange] = useState(false)
  const [authPage, setAuthPage] = useState<'login' | 'register'>('login')
  const [page, setPage] = useState('Dashboard')
  const [loading, setLoading] = useState(false)
  const [sidebar, setSidebar] = useState(false)
  const [toast, setToast] = useState('')
  const [visits, setVisits] = useState(initialVisits)
  const [pendingPayments, setPendingPayments] = useState(0)
  const me = useProfile(role === 'admin' ? accountName : '')
  const shownName = me.profile?.displayName || accountName
  const pendingCount = useMemo(() => visits.filter(v=>v.status === 'Waiting').length, [visits])

  useEffect(() => {
    const started = Date.now()
    fetch('/api/session', { credentials: 'include' })
      .then(async response => response.ok ? response.json() : null)
      .then(account => { if (account) { setAccountName(account.username); setMustChange(!!account.mustChangePassword); setRole(account.role === 'ADMIN' ? 'admin' : 'patient') } })
      .catch(() => undefined)
      .finally(() => setTimeout(() => setBooting(false), Math.max(0, 900 - (Date.now() - started))))
  }, [])
  useEffect(() => { if (!toast) return; const timer = setTimeout(() => setToast(''), 3200); return () => clearTimeout(timer) }, [toast])
  const [visitDetailId, setVisitDetailId] = useState<string | null>(null)
  const [patientCount, setPatientCount] = useState(0)
  const [visitStats, setVisitStats] = useState({ waiting: 0, total: 0 })
  const [dashboardLogs, setDashboardLogs] = useState<any[]>([])

  useEffect(() => {
    if (role !== 'admin') return
    const loadDashboardData = () => {
        Promise.all([
            fetch('/api/dashboard', { credentials: 'include' }),
            fetch('/api/patients/count', { credentials: 'include' }),
            fetch('/api/visits?status=', { credentials: 'include' }),
            fetch('/api/logs', { credentials: 'include' }),
        ])
        .then(async ([dashboardRes, countRes, visitsRes, logsRes]) => {
            if (!dashboardRes.ok) throw new Error('Dashboard failed')
            if (!countRes.ok) throw new Error('Count failed')
            if (!visitsRes.ok) throw new Error('Visits failed')
            if (!logsRes.ok) throw new Error('Logs failed')
            return [await dashboardRes.json(), await countRes.json(), await visitsRes.json(), await logsRes.json()]
        })
        .then(([data, countData, allVisits, logs]) => {
            setPendingPayments(Number(data.pendingPayments || 0))
            setPatientCount(Number(countData.total || 0))
            const waitingCount = allVisits.filter((v: any) => v.status === 'WAITING').length
            setVisitStats({ waiting: waitingCount, total: allVisits.length })
            setVisits((data.activeVisits || []).map((visit: any, index: number) => {
                const name = `${visit.first_name} ${visit.last_name}`
                const status = String(visit.status || '').toLowerCase().split('_').map((word: string, i: number) => i === 0 ? word[0]?.toUpperCase() + word.slice(1) : word).join(' ')
                const time = new Date(visit.check_in_time)
                return { id: `VT-${visit.visit_id}`, patient: name, initials: `${visit.first_name?.[0] || ''}${visit.last_name?.[0] || ''}`, reason: visit.reason_for_visit, status, time: Number.isNaN(time.getTime()) ? '—' : time.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }), wait: 'Live', tone: ['mint','blue','lilac','peach'][index % 4] }
            }))
            setDashboardLogs(logs)
        })
        .catch(() => console.error('Dashboard polling failed'))
    }

    loadDashboardData()
    const timer = setInterval(loadDashboardData, 5000)
    window.addEventListener('admito:changed', loadDashboardData)
    return () => { clearInterval(timer); window.removeEventListener('admito:changed', loadDashboardData) }
}, [role])

  function openVisitDetail(id: string) {
    setVisitDetailId(id.replace('VT-', ''))
  }

  function closeVisitDetail() {
    setVisitDetailId(null)
  }

  function navigate(next: string) {
    if (next === page) { setSidebar(false); return }
    setLoading(true); setSidebar(false)
    setTimeout(() => { setPage(next); setLoading(false); window.scrollTo({top:0,behavior:'smooth'}) }, 420)
  }
  async function advanceStatus(id: string) {
    const order = ['Waiting','Being Attended','Ready For Discharge']
    const visit = visits.find(item => item.id === id)
    if (!visit) return
    const current = visit.status.replace(/\b\w/g, char => char.toUpperCase())
    const next = order[(order.indexOf(current) + 1) % order.length]
    const apiStatus = next.toUpperCase().replaceAll(' ', '_')
    try {
      const response = await fetch(`/api/visits/${id.replace('VT-', '')}/status`, { method: 'PATCH', credentials: 'include', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ status: apiStatus }) })
      if (!response.ok) throw new Error()
      setVisits(items => items.map(item => item.id === id ? { ...item, status: next === 'Being Attended' ? 'Being attended' : next === 'Ready For Discharge' ? 'Ready for discharge' : next } : item))
      setToast('Visit status updated in MySQL')
    } catch { setToast('Status update failed') }
  }

  async function logout() {
    await fetch('/api/logout', { method: 'POST', credentials: 'include' }).catch(() => undefined)
    setRole(null)
    setMustChange(false)
    setPage('Dashboard')
  }

  if (booting) return <Splash />
  if (!role) return authPage === 'register'
    ? <Register onBack={() => setAuthPage('login')} />
    : <Login onLogin={(nextRole, username, forced) => { setAccountName(username); setMustChange(forced); setRole(nextRole) }} onRegister={() => setAuthPage('register')} />
  if (mustChange) return <ForcePassword username={accountName} onDone={() => setMustChange(false)} onLogout={logout} />
  if (role === 'patient') return <PatientPortal username={accountName} onLogout={logout} />
  if (visitDetailId) return <><VisitDetailPage visitId={visitDetailId} onToast={setToast} onBack={closeVisitDetail} />
    {toast && <div className="toast" role="status"><span><Icon name="activity" size={16}/></span><div><strong>Admito</strong><p>{toast}</p></div><button onClick={()=>setToast('')}><Icon name="x" size={17}/></button></div>}</>
  return <div className="app-shell">
    <div className={`mobile-shade ${sidebar?'show':''}`} onClick={()=>setSidebar(false)} />
    <aside className={`sidebar ${sidebar?'open':''}`}>
      <div className="brand"><span><Icon name="heart" size={22}/></span><strong>admito<em>.</em></strong><button onClick={()=>setSidebar(false)}><Icon name="x"/></button></div>
      {clinic && <div className="clinic-name">{clinic}</div>}
      <figure className="verse"><blockquote>“Praise the LORD, my soul, and don’t forget all his benefits, who forgives all your sins, who heals all your diseases.”</blockquote><figcaption>Psalm 103:2–3</figcaption></figure>
      <nav>
        <p>Workspace</p>
        {nav.map(item => {
          let badge: React.ReactNode = null
          if (item.label === 'Visits') badge = <b>{visitStats.waiting}</b>
          else if (item.label === 'Patients') badge = <b>{patientCount}</b>
          return <button key={item.label} className={page===item.label?'active':''} onClick={()=>navigate(item.label)}><Icon name={item.icon}/><span>{item.label}</span>{badge}</button>
        })}
      </nav>
      <div className="profile"><button className="me-open" onClick={()=>navigate('My profile')} title="View and edit my profile"><span className="profile-avatar"><AvatarContent profile={me.profile} name={accountName}/><i /></span><span className="me-text"><strong>{shownName}</strong><span>Administrator</span></span></button><button aria-label="Log out" onClick={logout}><Icon name="logout" size={19}/></button></div>
    </aside>
    <div className="workspace">
      <header className="topbar"><button className="menu-button" onClick={()=>setSidebar(true)}><Icon name="menu"/></button><div className="mobile-brand">admito<span>.</span></div><label className="global-search"><Icon name="search" size={18}/><input placeholder="Search patients, visits, or records..." /><kbd>⌘ K</kbd></label><div className="top-actions"><button className="mini-profile me-open" onClick={()=>navigate('My profile')} title="View and edit my profile"><span><AvatarContent profile={me.profile} name={accountName}/></span><p><strong>{shownName}</strong><small>Administrator</small></p></button></div></header>
      <main>{loading ? <PageSkeleton /> : page === 'Dashboard' ? <Dashboard visits={visits} pendingPayments={pendingPayments} username={accountName} onNavigate={navigate} onOpenDetail={openVisitDetail} patientCount={patientCount} logs={dashboardLogs}/> : page === 'Patients' ? <Patients onToast={setToast} onOpenDetail={openVisitDetail}/> : page === 'Visits' ? <VisitsPage onNavigate={navigate} onToast={setToast} onOpenDetail={openVisitDetail}/> : page === 'Procedures' || page === 'Discounts' ? <CatalogPage page={page} onToast={setToast}/> : page === 'Staff accounts' ? <AccountsPage onToast={setToast} username={accountName} onNavigate={navigate}/> : page === 'Activity logs' ? <LogsPage onToast={setToast}/> : page === 'My profile' ? <ProfilePage profile={me.profile} error={me.error} reload={me.reload} onChange={me.setProfile}/> : <PlaceholderPage page={page}/>}</main>
      <footer><span>Admito clinic management system</span><span>System online <i/> · v1.0</span></footer>
    </div>
    {toast && <div className="toast"><span><Icon name="check" size={16}/></span><div><strong>Admito</strong><p>{toast}</p></div><button onClick={()=>setToast('')}><Icon name="x" size={17}/></button></div>}
  </div>
}
