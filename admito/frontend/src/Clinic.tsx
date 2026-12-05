import { FormEvent, useEffect, useState, useSyncExternalStore } from 'react'

// One shared value, so every screen updates as soon as an admin saves a new name.
let clinicName = ''
const listeners = new Set<() => void>()
function publish(name: string) { clinicName = name; listeners.forEach(listener => listener()) }
function subscribe(listener: () => void) { listeners.add(listener); return () => { listeners.delete(listener) } }

/** The saved clinic name, or an empty string if none has been entered yet. */
export function useClinicName() {
  const name = useSyncExternalStore(subscribe, () => clinicName)
  useEffect(() => {
    fetch('/api/clinic').then(response => response.ok ? response.json() : Promise.reject())
      .then(result => publish(result.name || '')).catch(() => undefined)
  }, [])
  return name
}

/** Admin-only form for entering the clinic name. */
export function ClinicSettings() {
  const saved = useClinicName()
  const [name, setName] = useState(saved)
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState<{ ok: boolean; text: string } | null>(null)
  useEffect(() => { setName(saved) }, [saved])

  async function save(e: FormEvent) {
    e.preventDefault()
    if (!name.trim()) return setNote({ ok: false, text: 'Enter the clinic name.' })
    setBusy(true); setNote(null)
    try {
      const response = await fetch('/api/clinic', {
        method: 'PUT', credentials: 'include', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name: name.trim() }),
      })
      const result = await response.json().catch(() => ({}))
      if (!response.ok) throw new Error(result.error || 'The clinic name could not be saved.')
      publish(result.name); setName(result.name)
      setNote({ ok: true, text: 'Clinic name saved.' })
    } catch (reason) { setNote({ ok: false, text: reason instanceof Error ? reason.message : 'The clinic name could not be saved.' }) }
    finally { setBusy(false) }
  }

  return <form className="me-card" onSubmit={save}>
    <div className="me-card-head"><h2>Clinic name</h2></div>
    <div className="form-grid"><label className="full">Name shown to all users<input value={name} onChange={e => { setName(e.target.value); setNote(null) }} maxLength={100} required placeholder="Enter your clinic name" /></label></div>
    {note && <p className={`me-note ${note.ok ? 'ok' : 'err'}`} role="status">{note.text}</p>}
    <div className="modal-actions"><button className="primary" disabled={busy || name.trim() === saved}>{busy ? 'Saving…' : 'Save clinic name'}</button></div>
  </form>
}
