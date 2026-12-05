const stillPreferred = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches

/** React removes a pop-up at once, so a copy is left behind just long enough to animate it closing. */
export function animateClosingPopups() {
  new MutationObserver(changes => {
    if (stillPreferred()) return
    changes.forEach(change => change.removedNodes.forEach(node => {
      if (!(node instanceof HTMLElement) || !node.classList.contains('modal-wrap') || node.classList.contains('closing')) return
      const copy = node.cloneNode(true) as HTMLElement
      const typed = node.querySelectorAll<HTMLInputElement>('input, select, textarea')
      copy.querySelectorAll<HTMLInputElement>('input, select, textarea').forEach((field, i) => { if (field.type !== 'file') field.value = typed[i].value })
      copy.querySelectorAll('[id], [name]').forEach(el => { el.removeAttribute('id'); el.removeAttribute('name') })
      copy.classList.add('closing')
      copy.setAttribute('aria-hidden', 'true')
      copy.inert = true
      document.body.appendChild(copy)
      setTimeout(() => copy.remove(), 220)
    }))
  }).observe(document.body, { childList: true, subtree: true })
}
