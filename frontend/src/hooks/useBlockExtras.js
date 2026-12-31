import { useEffect, useRef, useState } from 'react'
import * as api from '../api/notes'

let counter = 0
const tmpKey = () => `new-${++counter}`

function normalizeAnchor(raw) {
  return typeof raw === 'string' && raw.trim().toUpperCase() === 'END' ? 'END' : 'START'
}

const notesSig = (list) => list.map((n) => `${n.noteID ?? 'new'}:${n.content}:${n.completed}`).join('|')
const remSig = (list) => list.map((r) => `${r.reminderID ?? 'new'}:${r.offsetMinutes}:${r.anchor}`).join('|')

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
  const [draft, setDraft] = useState('')
  const orig = useRef({ notes: [], reminders: [] })
  const [origSigs, setOrigSigs] = useState({ notes: '', reminders: '' })

  const syncOrigSigs = () => {
    setOrigSigs({
      notes: notesSig(orig.current.notes),
      reminders: remSig(orig.current.reminders),
    })
  }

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
        setOrigSigs({ notes: notesSig(ns), reminders: remSig(rs) })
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

  // Call after the block itself is saved. Tracks per-request success so retries never duplicate notes or flip toggles.
  async function save(id) {
    const o = orig.current
    const pendingDraft = draft.trim()
    const nextNotes = pendingDraft
      ? [...notes, { key: tmpKey(), content: pendingDraft, completed: false }]
      : [...notes]
    if (pendingDraft) {
      setNotes(nextNotes)
      setDraft('')
    }
    const nextReminders = [...reminders]
    const keepNotes = new Set(nextNotes.map((n) => n.noteID).filter(Boolean))
    const keepReminders = new Set(nextReminders.map((r) => r.reminderID).filter(Boolean))

    const tasks = []

    for (const n of o.notes) {
      if (!keepNotes.has(n.noteID)) {
        tasks.push({
          run: () => api.deleteNote(n.noteID),
          onSuccess: () => {
            orig.current = { ...orig.current, notes: orig.current.notes.filter((x) => x.noteID !== n.noteID) }
          },
        })
      }
    }
    for (const r of o.reminders) {
      if (!keepReminders.has(r.reminderID)) {
        tasks.push({
          run: () => api.deleteReminder(r.reminderID),
          onSuccess: () => {
            orig.current = {
              ...orig.current,
              reminders: orig.current.reminders.filter((x) => x.reminderID !== r.reminderID),
            }
          },
        })
      }
    }
    for (const n of nextNotes) {
      if (!n.noteID) {
        tasks.push({
          run: () => api.addNote(id, n.content, n.completed),
          onSuccess: (created) => {
            const real = {
              key: created?.noteID ?? n.key,
              noteID: created?.noteID,
              content: n.content,
              completed: n.completed,
            }
            if (real.noteID) {
              orig.current = { ...orig.current, notes: [...orig.current.notes, real] }
              setNotes((curr) => curr.map((item) => (item.key === n.key ? real : item)))
            }
          },
        })
      } else if (o.notes.find((x) => x.noteID === n.noteID)?.completed !== n.completed) {
        tasks.push({
          run: () => api.toggleNote(n.noteID),
          onSuccess: () => {
            orig.current = {
              ...orig.current,
              notes: orig.current.notes.map((x) => (x.noteID === n.noteID ? { ...x, completed: n.completed } : x)),
            }
          },
        })
      }
    }
    for (const r of nextReminders) {
      if (!r.reminderID) {
        tasks.push({
          run: () => api.addReminder(id, r.offsetMinutes, r.anchor),
          onSuccess: (created) => {
            const real = {
              key: created?.reminderID ?? r.key,
              reminderID: created?.reminderID,
              offsetMinutes: r.offsetMinutes,
              anchor: r.anchor,
              sent: false,
            }
            if (real.reminderID) {
              orig.current = { ...orig.current, reminders: [...orig.current.reminders, real] }
              setReminders((curr) => curr.map((item) => (item.key === r.key ? real : item)))
            }
          },
        })
      } else {
        const prev = o.reminders.find((x) => x.reminderID === r.reminderID)
        if (prev?.offsetMinutes !== r.offsetMinutes || prev?.anchor !== r.anchor) {
          tasks.push({
            run: () => api.updateReminder(r.reminderID, r.offsetMinutes, r.anchor),
            onSuccess: () => {
              orig.current = {
                ...orig.current,
                reminders: orig.current.reminders.map((x) =>
                  x.reminderID === r.reminderID ? { ...x, offsetMinutes: r.offsetMinutes, anchor: r.anchor, sent: false } : x,
                ),
              }
            },
          })
        }
      }
    }

    const results = await Promise.allSettled(tasks.map((t) => t.run()))
    let firstError = null
    results.forEach((res, i) => {
      if (res.status === 'fulfilled') {
        tasks[i].onSuccess(res.value)
      } else if (!firstError) {
        firstError = res.reason
      }
    })
    syncOrigSigs()
    if (firstError) throw firstError
  }

  const currNotesSig = notesSig(notes)
  const currRemSig = remSig(reminders)
  const extrasDirty =
    Boolean(draft.trim()) ||
    (blockId ? origSigs.notes !== currNotesSig || origSigs.reminders !== currRemSig : notes.length > 0)

  return {
    notes,
    reminders,
    loading,
    error,
    draft,
    setDraft,
    dirty: extrasDirty,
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