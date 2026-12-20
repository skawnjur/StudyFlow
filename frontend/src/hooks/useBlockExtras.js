import { useEffect, useRef, useState } from 'react'
import * as api from '../api/notes'

let counter = 0
const tmpKey = () => `new-${++counter}`

function normalizeAnchor(raw) {
  return typeof raw === 'string' && raw.trim().toUpperCase() === 'END' ? 'END' : 'START'
}

export function useBlockExtras(blockId) {
  const [notes, setNotes] = useState([])
  // TODO(you) — Step 3: Auto-add default reminders for brand-new blocks (!blockId).
  // Right now new blocks start with [].
  // Change the initial state so when !blockId, every new block (CLASS, STUDY, PERSONAL)
  // starts with:
  //   1) { key: tmpKey(), offsetMinutes: 0, anchor: 'START', sent: false }  ("At start")
  //   2) { key: tmpKey(), offsetMinutes: 0, anchor: 'END', sent: false }    ("At end")
  // (Optionally also keep a "5 minutes before start" row if you want!)
  const [reminders, setReminders] = useState(() => {
    return blockId
      ? []
      : [
          { key: tmpKey(), offsetMinutes: 5, anchor: 'START', sent: false }, // 5 minutes before start
          { key: tmpKey(), offsetMinutes: 0, anchor: 'START', sent: false }, // when starts
          { key: tmpKey(), offsetMinutes: 0, anchor: 'END', sent: false }, // when ends
        ]
  })

  const [loading, setLoading] = useState(Boolean(blockId))
  const [error, setError] = useState('')
  const orig = useRef({ notes: [], reminders: [] })

  useEffect(() => {
    if (!blockId) return
    let cancelled = false
    Promise.all([api.listNotes(blockId), api.listReminders(blockId)])
      .then(([n, r]) => {
        if (cancelled) return
        // Jackson drops the "is" prefix, so isCompleted/isSent arrive as completed/sent
        const ns = n.map((x) => ({ key: x.noteID, noteID: x.noteID, content: x.content, completed: x.completed ?? x.isCompleted ?? false }))
        const rs = r.map((x) => ({
          key: x.reminderID,
          reminderID: x.reminderID,
          offsetMinutes: x.offsetMinutes,
          anchor: normalizeAnchor(x.anchor),
          sent: x.sent ?? x.isSent ?? false,
        }))
        orig.current = { notes: ns, reminders: rs }
        setNotes(ns)
        setReminders(rs)
        setLoading(false)
      })
      .catch((e) => {
        if (cancelled) return
        setError(e.message)
        setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [blockId])

  const addNote = (content) => setNotes((ns) => [...ns, { key: tmpKey(), content, completed: false }])
  const toggleNote = (key) => setNotes((ns) => ns.map((n) => (n.key === key ? { ...n, completed: !n.completed } : n)))
  const removeNote = (key) => setNotes((ns) => ns.filter((n) => n.key !== key))

  const addReminder = () =>
    setReminders((rs) => [...rs, { key: tmpKey(), offsetMinutes: 15, anchor: 'START', sent: false }])
  const setOffset = (key, minutes) =>
    setReminders((rs) => rs.map((r) => (r.key === key ? { ...r, offsetMinutes: minutes, sent: false } : r)))
  const setAnchor = (key, anchor) =>
    setReminders((rs) =>
      rs.map((r) => (r.key === key ? { ...r, anchor: normalizeAnchor(anchor), sent: false } : r)),
    )
  const removeReminder = (key) => setReminders((rs) => rs.filter((r) => r.key !== key))

  // Call after the block itself is saved. Sends only what changed.
  async function save(id) {
    const o = orig.current
    const keepNotes = new Set(notes.map((n) => n.noteID).filter(Boolean))
    const keepReminders = new Set(reminders.map((r) => r.reminderID).filter(Boolean))
    await Promise.all([
      ...o.notes.filter((n) => !keepNotes.has(n.noteID)).map((n) => api.deleteNote(n.noteID)),
      ...o.reminders.filter((r) => !keepReminders.has(r.reminderID)).map((r) => api.deleteReminder(r.reminderID)),
      ...notes.filter((n) => !n.noteID).map((n) => api.addNote(id, n.content, n.completed)),
      ...notes
        .filter((n) => n.noteID && o.notes.find((x) => x.noteID === n.noteID)?.completed !== n.completed)
        .map((n) => api.toggleNote(n.noteID)),
      ...reminders.filter((r) => !r.reminderID).map((r) => api.addReminder(id, r.offsetMinutes, r.anchor)),
      ...reminders
        .filter((r) => {
          if (!r.reminderID) return false
          const prev = o.reminders.find((x) => x.reminderID === r.reminderID)
          return prev?.offsetMinutes !== r.offsetMinutes || prev?.anchor !== r.anchor
        })
        .map((r) => api.updateReminder(r.reminderID, r.offsetMinutes, r.anchor)),
    ])
  }

  return {
    notes,
    reminders,
    loading,
    error,
    addNote,
    toggleNote,
    removeNote,
    addReminder,
    setOffset,
    setAnchor,
    removeReminder,
    save,
  }
}