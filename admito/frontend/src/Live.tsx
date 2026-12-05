import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'

const CHANGED = 'admito:changed'
/** Call after saving or deleting, so counts and lists update straight away. */
export const announceChange = () => window.dispatchEvent(new Event(CHANGED))

/** Re-runs `refresh` every few seconds, when the window regains focus, and after a change. */
export function useAutoRefresh(refresh: () => void, every = 4000) {
  const latest = useRef(refresh)
  latest.current = refresh
  useEffect(() => {
    const run = () => { if (!document.hidden) latest.current() }
    const timer = setInterval(run, every)
    window.addEventListener('focus', run)
    window.addEventListener(CHANGED, run)
    return () => { clearInterval(timer); window.removeEventListener('focus', run); window.removeEventListener(CHANGED, run) }
  }, [every])
}

/** In-app delete confirmation. Any reason the delete is refused stays visible here. */
export function DeletePatientModal({ patient, onClose, onDeleted, onManage }: { patient: any; onClose: () => void; onDeleted: () => void; onManage: (visitId: number) => void }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const name = `${patient.first_name} ${patient.last_name}`
  const blocked = Boolean(patient.active_visit)

  async function remove() {
    setBusy(true); setError('')
    try {
      const response = await fetch(`/api/patients/${patient.patient_id}`, { method: 'DELETE', credentials: 'include' })
      const result = await response.json().catch(() => ({}))
      if (!response.ok) throw new Error(result.error || `Could not delete the patient (error ${response.status}).`)
      onDeleted()
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'Could not delete the patient.'); setBusy(false) }
  }

  return createPortal(<div className="modal-wrap" onMouseDown={onClose}><div className="modal vc-modal" role="dialog" aria-label="Delete patient" onMouseDown={e => e.stopPropagation()}>
    <button type="button" className="modal-close" aria-label="Close" onClick={onClose}>×</button>
    <h2>{blocked ? 'Check out this patient first' : 'Delete patient?'}</h2>
    <p className="del-text">{blocked
      ? `${name} has an active visit, so the record cannot be deleted yet. Check the patient out, then delete.`
      : `This permanently deletes ${name}, including all of this patient's visits, bills, and payments. It cannot be undone.`}</p>
    {error && <p className="me-note err" role="alert">{error}</p>}
    <div className="modal-actions">
      <button type="button" className="secondary" onClick={onClose}>Cancel</button>
      {blocked
        ? patient.active_visit_id && <button type="button" className="primary" onClick={() => onManage(patient.active_visit_id)}>Manage visit</button>
        : <button type="button" className="primary" disabled={busy} onClick={remove}>{busy ? 'Deleting…' : 'Delete permanently'}</button>}
    </div>
  </div></div>, document.body)
}
