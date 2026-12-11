import { useEffect, useRef, useState } from 'react'
import * as api from '../api/notes'

let counter = 0
const tmpKey = () => `new-${++counter}`

export function useBlockExtras(blockId) {
  const [notes, setNotes] = useState([])
  const [reminders, setReminders] = useState([])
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
        const rs = r.map((x) => ({ key: x.reminderID, reminderID: x.reminderID, offsetMinutes: x.offsetMinutes, sent: x.sent ?? x.isSent ?? false }))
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

  const addReminder = () => setReminders((rs) => [...rs, { key: tmpKey(), offsetMinutes: 15, sent: false }])
  const setOffset = (key, minutes) =>
    setReminders((rs) => rs.map((r) => (r.key === key ? { ...r, offsetMinutes: minutes, sent: false } : r)))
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
      ...reminders.filter((r) => !r.reminderID).map((r) => api.addReminder(id, r.offsetMinutes)),
      ...reminders
        .filter((r) => r.reminderID && o.reminders.find((x) => x.reminderID === r.reminderID)?.offsetMinutes !== r.offsetMinutes)
        .map((r) => api.updateReminder(r.reminderID, r.offsetMinutes)),
    ])
  }

  return { notes, reminders, loading, error, addNote, toggleNote, removeNote, addReminder, setOffset, removeReminder, save }
}