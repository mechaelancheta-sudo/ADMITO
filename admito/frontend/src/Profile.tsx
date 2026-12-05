import { ChangeEvent, FormEvent, useCallback, useEffect, useRef, useState } from 'react'
import { ClinicSettings } from './Clinic'

export type ProfileData = {
  username: string; role: string; createdAt: string
  displayName: string; email: string; phone: string; bio: string; avatar: string
}

async function api(path: string, method = 'GET', body?: unknown) {
  const response = await fetch(path, {
    method, credentials: 'include',
    headers: body ? { 'Content-Type': 'application/json' } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  })
  const result = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(result.error || 'The request failed. Please try again.')
  return result
}

/** Loads the signed-in user's profile. `account` is the username, or empty when signed out. */
export function useProfile(account: string) {
  const [profile, setProfile] = useState<ProfileData | null>(null)
  const [error, setError] = useState('')
  const reload = useCallback(() => {
    setError('')
    api('/api/profile').then(setProfile).catch(reason => setError(reason.message))
  }, [])
  useEffect(() => { setProfile(null); if (account) reload() }, [account, reload])
  // Never show the previous user's profile while the next one is loading.
  return { profile: profile?.username === account ? profile : null, setProfile, error, reload }
}

/** Shows the profile picture, or initials when there is none. */
export function AvatarContent({ profile, name }: { profile: ProfileData | null; name: string }) {
  if (profile?.avatar) return <img className="me-img" src={profile.avatar} alt="" />
  return <>{(profile?.displayName || name).slice(0, 2).toUpperCase()}</>
}

/** Centre-crops the chosen photo to a square and shrinks it, so large phone photos upload fine. */
function shrinkImage(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file)
    const image = new Image()
    image.onload = () => {
      const side = Math.min(image.width, image.height)
      const canvas = document.createElement('canvas')
      canvas.width = canvas.height = 320
      const context = canvas.getContext('2d')!
      context.fillStyle = '#fff'
      context.fillRect(0, 0, 320, 320)
      context.drawImage(image, (image.width - side) / 2, (image.height - side) / 2, side, side, 0, 0, 320, 320)
      URL.revokeObjectURL(url)
      resolve(canvas.toDataURL('image/jpeg', 0.86))
    }
    image.onerror = () => { URL.revokeObjectURL(url); reject(new Error('That picture could not be opened.')) }
    image.src = url
  })
}

type Note = { ok: boolean; text: string } | null
const Message = ({ note }: { note: Note }) => note ? <p className={`me-note ${note.ok ? 'ok' : 'err'}`} role="status">{note.text}</p> : null
const message = (reason: unknown) => reason instanceof Error ? reason.message : 'Something went wrong.'
const emptyPasswords = { current: '', password: '', confirm: '' }
const pick = (p: ProfileData) => ({ displayName: p.displayName, email: p.email, phone: p.phone, bio: p.bio })

type Props = { profile: ProfileData | null; error: string; reload: () => void; onChange: (profile: ProfileData) => void }

export function ProfilePage(props: Props) {
  if (!props.profile) return <section className="me-page"><article className="me-card">
    {props.error ? <><p className="me-note err">{props.error}</p><button className="secondary" onClick={props.reload}>Try again</button></> : <p>Loading your profile…</p>}
  </article></section>
  return <ProfileEditor {...props} profile={props.profile} />
}

function ProfileEditor({ profile, onChange }: Props & { profile: ProfileData }) {
  const [editing, setEditing] = useState(false)
  const [form, setForm] = useState(pick(profile))
  const [preview, setPreview] = useState('')
  const [passwords, setPasswords] = useState(emptyPasswords)
  const [showPassword, setShowPassword] = useState(false)
  const [busy, setBusy] = useState('')
  const [photoNote, setPhotoNote] = useState<Note>(null)
  const [detailNote, setDetailNote] = useState<Note>(null)
  const [passwordNote, setPasswordNote] = useState<Note>(null)
  const fileInput = useRef<HTMLInputElement>(null)
  const isAdmin = profile.role === 'ADMIN'
  const joined = new Date(profile.createdAt.replace(' ', 'T'))

  async function choosePhoto(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0]
    e.target.value = '' // lets the same file be chosen again
    if (!file) return
    setPhotoNote(null)
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) return setPhotoNote({ ok: false, text: 'Choose a JPG, PNG or WebP picture.' })
    if (file.size > 10 * 1024 * 1024) return setPhotoNote({ ok: false, text: 'Choose a picture smaller than 10 MB.' })
    try { setPreview(await shrinkImage(file)) } catch (reason) { setPhotoNote({ ok: false, text: message(reason) }) }
  }

  async function photoRequest(method: 'PUT' | 'DELETE') {
    setBusy('photo'); setPhotoNote(null)
    try {
      onChange(await api('/api/profile/avatar', method, method === 'PUT' ? { image: preview } : undefined))
      setPreview('')
      setPhotoNote({ ok: true, text: method === 'PUT' ? 'Profile picture saved.' : 'Profile picture removed.' })
    } catch (reason) { setPhotoNote({ ok: false, text: message(reason) }) }
    finally { setBusy('') }
  }

  async function saveDetails(e: FormEvent) {
    e.preventDefault()
    setBusy('details'); setDetailNote(null)
    try {
      const saved: ProfileData = await api('/api/profile', 'PUT', form)
      onChange(saved); setForm(pick(saved)); setEditing(false)
      setDetailNote({ ok: true, text: 'Profile saved.' })
    } catch (reason) { setDetailNote({ ok: false, text: message(reason) }) }
    finally { setBusy('') }
  }

  async function savePassword(e: FormEvent) {
    e.preventDefault()
    setBusy('password'); setPasswordNote(null)
    try {
      await api('/api/profile/password', 'PUT', passwords)
      setPasswords(emptyPasswords); setShowPassword(false)
      setPasswordNote({ ok: true, text: 'Password changed. Use it the next time you log in.' })
    } catch (reason) { setPasswordNote({ ok: false, text: message(reason) }) }
    finally { setBusy('') }
  }

  const field = (key: keyof typeof form) => ({
    value: form[key], disabled: !editing,
    onChange: (e: ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => setForm({ ...form, [key]: e.target.value }),
  })

  return <section className="me-page">
    <header className="page-heading"><div><p className="eyebrow">Account</p><h1>My profile</h1><p>{isAdmin ? 'Manage your picture, personal details, password, and clinic name.' : 'Manage your picture, personal details, and password.'}</p></div></header>
    <div className="me-grid">
      <article className="me-card me-summary">
        <div className="me-photo">{preview ? <img className="me-img" src={preview} alt="Preview of your new profile picture" /> : <AvatarContent profile={profile} name={profile.username} />}</div>
        <h2>{profile.displayName || profile.username}</h2>
        <p>@{profile.username}</p>
        <b className="me-role">{isAdmin ? 'Administrator' : 'Patient account'}</b>
        <input ref={fileInput} type="file" accept="image/jpeg,image/png,image/webp" onChange={choosePhoto} hidden />
        <div className="me-buttons">
          {preview ? <>
            <button className="primary" disabled={!!busy} onClick={() => photoRequest('PUT')}>{busy === 'photo' ? 'Saving…' : 'Save picture'}</button>
            <button className="secondary" disabled={!!busy} onClick={() => { setPreview(''); setPhotoNote(null) }}>Cancel</button>
          </> : <>
            <button className="primary" disabled={!!busy} onClick={() => fileInput.current?.click()}>{profile.avatar ? 'Change picture' : 'Add picture'}</button>
            {profile.avatar && <button className="secondary" disabled={!!busy} onClick={() => { if (window.confirm('Remove your profile picture?')) photoRequest('DELETE') }}>Remove</button>}
          </>}
        </div>
        <small>JPG, PNG or WebP, up to 10 MB. It is cropped to a square.</small>
        <Message note={photoNote} />
        {!Number.isNaN(joined.getTime()) && <small className="me-joined">Member since {joined.toLocaleDateString('en-US', { month: 'long', year: 'numeric' })}</small>}
      </article>

      <div className="me-stack">
        {isAdmin && <ClinicSettings />}
        <form className="me-card" onSubmit={saveDetails}>
          <div className="me-card-head"><h2>Personal details</h2>{!editing && <button type="button" className="secondary" onClick={() => { setForm(pick(profile)); setEditing(true); setDetailNote(null) }}>Edit profile</button>}</div>
          <div className="form-grid">
            <label>Display name<input {...field('displayName')} maxLength={80} placeholder={editing ? 'Your full name' : 'Not set'} /></label>
            <label>Username<input value={profile.username} disabled readOnly /></label>
            <label>Email<input {...field('email')} type="email" maxLength={120} placeholder={editing ? 'name@example.com' : 'Not set'} /></label>
            <label>Phone<input {...field('phone')} type="tel" maxLength={30} pattern="[0-9+ ]*" title="Digits, spaces and + only" placeholder={editing ? '09XX XXX XXXX' : 'Not set'} /></label>
            <label className="full">About me<textarea {...field('bio')} maxLength={300} placeholder={editing ? 'A short note about yourself' : 'Not set'} />{editing && <span className="me-count">{form.bio.length}/300</span>}</label>
          </div>
          <Message note={detailNote} />
          {editing && <div className="modal-actions">
            <button type="button" className="secondary" disabled={!!busy} onClick={() => { setForm(pick(profile)); setEditing(false); setDetailNote(null) }}>Cancel</button>
            <button className="primary" disabled={!!busy}>{busy === 'details' ? 'Saving…' : 'Save changes'}</button>
          </div>}
        </form>

        <form className="me-card" onSubmit={savePassword}>
          <div className="me-card-head"><h2>Change password</h2></div>
          <div className="form-grid">
            <label className="full">Current password<input type={showPassword ? 'text' : 'password'} autoComplete="current-password" required value={passwords.current} onChange={e => setPasswords({ ...passwords, current: e.target.value })} /></label>
            <label>New password (min 6)<input type={showPassword ? 'text' : 'password'} autoComplete="new-password" required minLength={6} value={passwords.password} onChange={e => setPasswords({ ...passwords, password: e.target.value })} /></label>
            <label>Confirm new password<input type={showPassword ? 'text' : 'password'} autoComplete="new-password" required value={passwords.confirm} onChange={e => setPasswords({ ...passwords, confirm: e.target.value })} /></label>
          </div>
          <label className="me-show"><input type="checkbox" checked={showPassword} onChange={e => setShowPassword(e.target.checked)} /> Show passwords</label>
          <Message note={passwordNote} />
          <div className="modal-actions"><button className="primary" disabled={!!busy}>{busy === 'password' ? 'Updating…' : 'Update password'}</button></div>
        </form>
      </div>
    </div>
  </section>
}

/** Shown right after sign-in when an administrator gave the account a temporary password. */
export function ForcePassword({ username, onDone, onLogout }: { username: string; onDone: () => void; onLogout: () => void }) {
  const [passwords, setPasswords] = useState(emptyPasswords)
  const [show, setShow] = useState(false)
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState<Note>(null)
  async function submit(e: FormEvent) {
    e.preventDefault(); setBusy(true); setNote(null)
    try { await api('/api/profile/password', 'PUT', passwords); onDone() }
    catch (reason) { setNote({ ok: false, text: message(reason) }) }
    finally { setBusy(false) }
  }
  const type = show ? 'text' : 'password'
  return <section className="me-page force-page"><form className="me-card" onSubmit={submit}>
    <div className="me-card-head"><h2>Choose your own password</h2></div>
    <p className="staff-hint">Hello, {username}. An administrator gave you a temporary password. Set a new one to continue.</p>
    <div className="form-grid">
      <label className="full">Temporary password<input type={type} autoComplete="current-password" required value={passwords.current} onChange={e => setPasswords({ ...passwords, current: e.target.value })} /></label>
      <label>New password (min 6)<input type={type} autoComplete="new-password" required minLength={6} value={passwords.password} onChange={e => setPasswords({ ...passwords, password: e.target.value })} /></label>
      <label>Confirm new password<input type={type} autoComplete="new-password" required value={passwords.confirm} onChange={e => setPasswords({ ...passwords, confirm: e.target.value })} /></label>
    </div>
    <label className="me-show"><input type="checkbox" checked={show} onChange={e => setShow(e.target.checked)} /> Show passwords</label>
    <Message note={note} />
    <div className="modal-actions"><button type="button" className="secondary" disabled={busy} onClick={onLogout}>Log out</button><button className="primary" disabled={busy}>{busy ? 'Saving…' : 'Save and continue'}</button></div>
  </form></section>
}
