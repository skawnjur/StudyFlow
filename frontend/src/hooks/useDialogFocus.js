import { useEffect } from 'react'

const FOCUSABLE =
  'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

// Keeps keyboard focus trapped inside a modal dialog and restores focus to the opener on close.
export function useDialogFocus(containerRef, active = true) {
  useEffect(() => {
    if (!active) return undefined
    const container = containerRef.current
    if (!container) return undefined

    const previous = document.activeElement

    // Focus the first focusable control only if a child didn't already grab focus (e.g. firstRef).
    if (!container.contains(document.activeElement)) {
      const first = container.querySelector(FOCUSABLE)
      first?.focus()
    }

    function onKeyDown(e) {
      if (e.key !== 'Tab') return
      // When multiple dialogs are stacked, only let the topmost modal trap Tab.
      const openDialogs = document.querySelectorAll('[role="dialog"][aria-modal="true"]')
      if (openDialogs.length > 1 && openDialogs[openDialogs.length - 1] !== container) return
      const nodes = Array.from(container.querySelectorAll(FOCUSABLE)).filter(
        (el) => el.offsetParent !== null,
      )
      if (nodes.length === 0) return
      const first = nodes[0]
      const last = nodes[nodes.length - 1]
      if (e.shiftKey) {
        if (document.activeElement === first || !container.contains(document.activeElement)) {
          e.preventDefault()
          last.focus()
        }
      } else if (document.activeElement === last || !container.contains(document.activeElement)) {
        e.preventDefault()
        first.focus()
      }
    }

    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      if (previous && typeof previous.focus === 'function' && document.contains(previous)) {
        previous.focus()
      }
    }
  }, [containerRef, active])
}
