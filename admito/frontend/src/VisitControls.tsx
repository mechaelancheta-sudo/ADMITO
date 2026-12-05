import { useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import { announceChange } from './Live'

const STEPS = [
  { value: 'WAITING', label: 'Waiting' },
  { value: 'BEING_ATTENDED', label: 'Being attended' },
  { value: 'READY_FOR_DISCHARGE', label: 'Ready for discharge' },
]
const money = (value: unknown) => Number(value || 0).toLocaleString('en-PH', { style: 'currency', currency: 'PHP' })

async function send(path: string, method: string, body?: unknown) {
  const response = await fetch(path, {
    method, credentials: 'include',
    headers: body ? { 'Content-Type': 'application/json' } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  })
  const result = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(result.error || 'The request failed. Please try again.')
  return result
}

type Note = { ok: boolean; text: string } | null

/** Admin controls: change a visit's status, and check the patient out. */
export function VisitControls({ visit, onChanged, hidePrint = false }: { visit: any; onChanged: () => void | Promise<void>; hidePrint?: boolean }) {
  const [busy, setBusy] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [note, setNote] = useState<Note>(null)
  const balance = Number(visit.balance || 0)
  const done = visit.status === 'CHECKED_OUT'

  async function run(request: () => Promise<unknown>, success: string) {
    setBusy(true); setNote(null)
    try {
      await request()
      await onChanged()
      announceChange()
      setConfirming(false)
      setNote({ ok: true, text: success })
    } catch (reason) { setNote({ ok: false, text: reason instanceof Error ? reason.message : 'The request failed.' }) }
    finally { setBusy(false) }
  }

  return <div className="vc">
    {done ? <>
      <p className="vc-done">This patient is checked out{visit.check_out_time ? ` (${new Date(visit.check_out_time).toLocaleString()})` : ''}. This record is read-only. Only refunds are still possible.</p>
      {!hidePrint && <PrintReceipt visitId={visit.visit_id} />}
    </> : <>
      <h3>Visit status</h3>
      <div className="vc-steps">{STEPS.map((step, index) => <button type="button" key={step.value} aria-pressed={visit.status === step.value} disabled={busy || visit.status === step.value}
        onClick={() => run(() => send(`/api/visits/${visit.visit_id}/status`, 'PATCH', { status: step.value }), `Status changed to ${step.label}.`)}><span>{index + 1}</span>{step.label}</button>)}</div>
      <div className="vc-checkout">
        {balance > 0 && !visit.account_id && <WalkInCash visit={visit} busy={busy} onReceive={() => run(() => send(`/api/visits/${visit.visit_id}/cash`, 'POST', { amount: balance }), 'Cash payment recorded.')} />}
        <div><h3>Check out</h3><p>{balance > 0 ? `Balance due: ${money(balance)}. The bill must be fully paid first. ${visit.account_id ? 'The patient submits the payment in their portal, then you confirm it under billing and details.' : 'Record the cash once you receive it.'}` : 'No balance due. This patient can be checked out.'}</p></div>
        {confirming ? <div className="vc-confirm"><span>This cannot be undone.</span>
          <button type="button" className="secondary" disabled={busy} onClick={() => setConfirming(false)}>Cancel</button>
          <button type="button" className="primary" disabled={busy} onClick={() => run(() => send(`/api/visits/${visit.visit_id}/checkout`, 'POST'), 'Patient checked out.')}>{busy ? 'Checking out…' : 'Confirm check-out'}</button>
        </div> : <button type="button" className="primary" disabled={busy || balance > 0} onClick={() => { setNote(null); setConfirming(true) }}>Check out patient</button>}
      </div>
    </>}
    {note && <p className={`me-note ${note.ok ? 'ok' : 'err'}`} role="status">{note.text}</p>}
  </div>
}

/** Loads a finished visit's receipt out of sight and opens the print window. Works for walk-in and portal patients. */
export function PrintReceipt({ visitId, className = 'primary', bare = false, onError }: { visitId: number; className?: string; bare?: boolean; onError?: (message: string) => void }) {
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  function fail(text: string) { if (onError) onError(text); else setError(text) }
  function print() {
    setLoading(true); setError('')
    document.getElementById('admito-print-frame')?.remove()
    const frame = document.createElement('iframe')
    frame.id = 'admito-print-frame'; frame.title = 'Receipt to print'
    frame.style.cssText = 'position:fixed;left:-10000px;top:0;width:700px;height:1000px;border:0'
    frame.onload = () => {
      setLoading(false)
      // The "Receipt not available" and sign-in pages have no receipt sheet, so they are never printed.
      if (!frame.contentDocument?.querySelector('.sheet')) return fail('The receipt could not be loaded. Please try again.')
      frame.contentWindow?.focus()
      frame.contentWindow?.print()
    }
    frame.src = `/receipt/${visitId}?embed=1`
    document.body.appendChild(frame)
  }
  const button = <button type="button" className={className} disabled={loading} onClick={print}>{loading ? 'Preparing…' : 'Print receipt'}</button>
  if (bare) return button
  return <div style={{ marginTop: 12 }}>{button}{error && <p className="me-note err" role="alert">{error}</p>}</div>
}

/** For patients without a portal account: records the cash handed over at the front desk. */
function WalkInCash({ visit, busy, onReceive }: { visit: any; busy: boolean; onReceive: () => void }) {
  return <div className="vc-cash">
    <p>Walk-in patient (no portal account)</p>
    <button type="button" className="secondary" disabled={busy} onClick={() => { if (window.confirm(`Have you received ${money(visit.balance)} in cash? This records the payment.`)) onReceive() }}>Record {money(visit.balance)} cash received</button>
  </div>
}

/** Admin check-in: starts a visit for a patient record. */
export function CheckInModal({ patient, onClose, onDone }: { patient: any; onClose: () => void; onDone: (visitId: number) => void }) {
  const [procedureId, setProcedureId] = useState('')
  const [procedures, setProcedures] = useState<any[]>([])
  useEffect(() => { fetch('/api/procedures', { credentials: 'include' }).then(r => r.ok ? r.json() : []).then((rows: any[]) => setProcedures(rows.filter(r => Number(r.is_active) === 1))).catch(() => {}) }, [])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function submit(e: { preventDefault: () => void }) {
    e.preventDefault()
    if (!procedureId) return setError('Choose a procedure for the visit.')
    setBusy(true); setError('')
    try { const saved = await send(`/api/patients/${patient.patient_id}/checkin`, 'POST', { procedure_id: procedureId }); onDone(saved.visitId); announceChange() }
    catch (reason) { setError(reason instanceof Error ? reason.message : 'Check-in failed.'); setBusy(false) }
  }
  return createPortal(<div className="modal-wrap" onMouseDown={onClose}><form className="modal vc-modal" role="dialog" aria-label="Check in patient" onSubmit={submit} onMouseDown={e => e.stopPropagation()}>
    <button type="button" className="modal-close" aria-label="Close" onClick={onClose}>×</button>
    <h2>Check in patient</h2><p>{patient.first_name} {patient.last_name}</p>
    <div className="form-grid"><label className="full">Procedure<select autoFocus required value={procedureId} onChange={e => setProcedureId(e.target.value)}><option value="" disabled>Select a procedure</option>{procedures.map(item => <option key={item.procedure_id} value={item.procedure_id}>{item.procedure_name}</option>)}</select></label></div>
    {error && <p className="me-note err" role="alert">{error}</p>}
    <div className="modal-actions"><button type="button" className="secondary" onClick={onClose}>Cancel</button><button className="primary" disabled={busy}>{busy ? 'Checking in…' : 'Check in'}</button></div>
  </form></div>, document.body)
}

/** Pop-up used from the Visits and Patients lists. */
export function VisitModal({ visitId, onClose, onChanged, onOpenDetail }: { visitId: number; onClose: () => void; onChanged: () => void; onOpenDetail?: () => void }) {
  const [visit, setVisit] = useState<any>(null)
  const [error, setError] = useState('')
  async function load() { setVisit(await send(`/api/visits/${visitId}`, 'GET')) }
  useEffect(() => {
    load().catch(reason => setError(reason.message))
    const timer = setInterval(() => { if (!document.hidden) load().catch(() => {}) }, 3000)
    return () => clearInterval(timer)
  }, [visitId])
  // Rendered on <body> so the animated page section cannot clip the pop-up.
  return createPortal(<div className="modal-wrap" onMouseDown={onClose}><div className="modal vc-modal" role="dialog" aria-label="Manage visit" onMouseDown={e => e.stopPropagation()}>
    <button type="button" className="modal-close" aria-label="Close" onClick={onClose}>×</button>
    <h2>Manage visit #{visitId}</h2>
    {visit ? <><p>{visit.first_name} {visit.last_name} · {visit.reason_for_visit}</p><VisitControls visit={visit} onChanged={async () => { await load(); onChanged() }} /></> : <p>{error || 'Loading…'}</p>}
    <div className="modal-actions">{onOpenDetail && <button type="button" className="secondary" onClick={onOpenDetail}>Open billing and details</button>}<button type="button" className="secondary" onClick={onClose}>Close</button></div>
  </div></div>, document.body)
}

/** Patient portal: self check-out, offered once the clinic marks the visit ready for discharge. */
export function PatientCheckout({ visit, onDone }: { visit: any; onDone: () => void }) {
  const [busy, setBusy] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [error, setError] = useState('')
  if (visit.status !== 'READY_FOR_DISCHARGE') return null
  const balance = Number(visit.balance || 0)
  async function checkout() {
    setBusy(true); setError('')
    try { await send(`/api/patient/visits/${visit.visit_id}/checkout`, 'POST'); onDone() }
    catch (reason) { setError(reason instanceof Error ? reason.message : 'Check-out failed.'); setBusy(false) }
  }
  return <article className="me-card vc vc-patient">
    <div className="vc-checkout">
      <div><h3>Ready for check-out</h3><p>{balance > 0 ? `You can check out after your balance of ${money(balance)} is paid and confirmed by the cashier.` : 'You have no balance due.'}</p></div>
      {confirming ? <div className="vc-confirm"><span>End this visit?</span>
        <button type="button" className="secondary" disabled={busy} onClick={() => setConfirming(false)}>Cancel</button>
        <button type="button" className="primary" disabled={busy} onClick={checkout}>{busy ? 'Checking out…' : 'Confirm check-out'}</button>
      </div> : <button type="button" className="primary" disabled={balance > 0} onClick={() => setConfirming(true)}>Check out</button>}
    </div>
    {error && <p className="me-note err" role="alert">{error}</p>}
  </article>
}
