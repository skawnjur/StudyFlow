import { useState } from 'react'
import '../import.css'
import * as submissions from '../api/submissions'
import { toInputTime } from '../lib/blockUtils'

const ORDER = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN']
const SHORT = { MON: 'M', TUE: 'T', WED: 'W', THU: 'Th', FRI: 'F', SAT: 'Sat', SUN: 'Sun' }
const WORDS = {
  MON: 'MON', MONDAY: 'MON', TUE: 'TUE', TUES: 'TUE', TUESDAY: 'TUE', WED: 'WED', WEDNESDAY: 'WED',
  THU: 'THU', THUR: 'THU', THURS: 'THU', THURSDAY: 'THU', TH: 'THU', FRI: 'FRI', FRIDAY: 'FRI',
  SAT: 'SAT', SATURDAY: 'SAT', SUN: 'SUN', SUNDAY: 'SUN', SU: 'SUN',
}
const LETTERS = { M: 'MON', T: 'TUE', W: 'WED', R: 'THU', F: 'FRI', S: 'SAT' }
const TABS = [
  { id: 'image', label: 'Image', accept: 'image/png,image/jpeg,image/webp' },
  { id: 'doc', label: 'PDF / Doc', accept: 'application/pdf,.pdf,.txt,.csv' },
  { id: 'text', label: 'Paste Text', accept: '' },
]

// "M W F" / "TTh" / "Mon, Wed" -> ['MON','WED','FRI']
function parseDays(text) {
  const found = new Set()
  for (const token of text.toUpperCase().replace(/\bAND\b/g, ',').split(/[\s,/&;-]+/).filter(Boolean)) {
    if (WORDS[token]) { found.add(WORDS[token]); continue }
    for (let i = 0; i < token.length; i++) {
      if (token.startsWith('TH', i)) { found.add('THU'); i++ }
      else if (token.startsWith('SU', i)) { found.add('SUN'); i++ }
      else if (LETTERS[token[i]]) found.add(LETTERS[token[i]])
    }
  }
  return ORDER.filter((d) => found.has(d))
}
const formatDays = (codes) => ORDER.filter((d) => codes.includes(d)).map((d) => SHORT[d]).join(' ')

// The backend returns one block per day; group them back into one card per class.
function groupBlocks(blocks) {
  const groups = new Map()
  for (const b of blocks) {
    const key = [b.courseCode, b.title, b.startTime, b.endTime, b.roomLocation].join('|')
    if (!groups.has(key)) {
      groups.set(key, {
        key, blocks: [], removed: false,
        courseCode: b.courseCode ?? '', title: b.title ?? '', room: b.roomLocation ?? '',
        start: toInputTime(b.startTime), end: toInputTime(b.endTime),
      })
    }
    groups.get(key).blocks.push(b)
  }
  return [...groups.values()].map((g) => ({ ...g, days: formatDays(g.blocks.map((b) => b.dayOfWeek)) }))
}

export default function ImportVerify({ scheduleId, onClose }) {
  const [tab, setTab] = useState('image')
  const [file, setFile] = useState(null)
  const [text, setText] = useState('')
  const [parsing, setParsing] = useState(false)
  const [cards, setCards] = useState(null)
  const [replaceExisting, setReplaceExisting] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [confirmLeave, setConfirmLeave] = useState(false)

  const active = TABS.find((t) => t.id === tab)
  const canParse = tab === 'text' ? text.trim() !== '' : !!file
  const visible = cards?.filter((c) => !c.removed) ?? []
  const hasParsedBlocks = visible.length > 0
  const setCard = (key, patch) => setCards((cs) => cs.map((c) => (c.key === key ? { ...c, ...patch } : c)))

  function handleBack() {
    if (hasParsedBlocks && !confirmLeave) {
      setConfirmLeave(true)
      return
    }
    onClose()
  }

  function handleDiscardAndLeave() {
    // Preview-only parsing never mutates existing schedule blocks, so leaving discards only local preview state.
    onClose()
  }

  async function parse() {
    setParsing(true); setError(''); setConfirmLeave(false); setCards(null)
    try {
      const rec = tab === 'text'
        ? await submissions.submitText(scheduleId, text, { previewOnly: true })
        : await submissions.uploadSchedule(scheduleId, file, { previewOnly: true })
      setCards(groupBlocks(rec.parsedBlocks ?? []))
    } catch (e) {
      setError(e.message)
    } finally {
      setParsing(false)
    }
  }

  async function confirmAll() {
    const blocksToConfirm = []
    for (const c of visible) {
      const name = c.courseCode || c.title || 'a class'
      const days = parseDays(c.days)
      if (!days.length) return setError(`Check the days for ${name}.`)
      if (!c.start || !c.end || c.end <= c.start) return setError(`End time must be after start time for ${name}.`)
      const first = c.blocks[0] ?? {}
      for (const dayOfWeek of days) {
        blocksToConfirm.push({
          scheduleID: scheduleId,
          blockType: first.blockType || 'CLASS',
          courseCode: c.courseCode.trim(),
          title: c.title.trim(),
          roomLocation: c.room.trim(),
          dayOfWeek,
          startTime: `${c.start}:00`,
          endTime: `${c.end}:00`,
          priorityLevel: first.priorityLevel || 'NONE',
          colorHex: first.colorHex || null,
          verified: true,
        })
      }
    }
    if (blocksToConfirm.length === 0) return setError('Keep at least one class before confirming.')
    setSaving(true); setError('')
    try {
      await submissions.confirmImport(scheduleId, blocksToConfirm, replaceExisting)
      onClose()
    } catch (e) {
      setError(e.message)
      setSaving(false)
    }
  }

  return (
    <main className="workspace imp">
      <div className="imp-nav-row">
        <button type="button" className="btn btn-outline btn-sm imp-back" onClick={handleBack}>
          <svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M19 12H5" />
            <path d="M12 19l-7-7 7-7" />
          </svg>
          <span>Back to Dashboard</span>
        </button>
        {visible.length > 0 && (
          <span className="imp-unsaved">
            <svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z" />
              <line x1="12" y1="9" x2="12" y2="13" />
              <line x1="12" y1="17" x2="12.01" y2="17" />
            </svg>
            {visible.length} unsaved {visible.length === 1 ? 'class' : 'classes'}
          </span>
        )}
      </div>

      {confirmLeave && hasParsedBlocks && (
        <div className="imp-leave-bar" role="alert">
          <span>Leave without confirming? Your existing schedule is untouched, and this preview will be discarded.</span>
          <div className="imp-leave-actions">
            <button type="button" className="btn btn-outline btn-sm" onClick={() => setConfirmLeave(false)}>
              Stay
            </button>
            <button type="button" className="btn btn-danger btn-sm" onClick={handleDiscardAndLeave}>
              Discard &amp; Leave
            </button>
          </div>
        </div>
      )}

      <h1>Import &amp; Verify Class Schedule</h1>
      <p className="muted">Upload your class load, let AI extract it, then check the details before adding them to your grid.</p>

      <section className="imp-card">
        <h2>Step 1: Upload or Paste</h2>
        <div className="imp-tabs" role="tablist">
          {TABS.map((t) => (
            <button key={t.id} type="button" role="tab" aria-selected={tab === t.id}
              className={tab === t.id ? 'active' : ''}
              onClick={() => { setTab(t.id); setFile(null); setError('') }}>{t.label}</button>
          ))}
        </div>

        {tab === 'text' ? (
          <textarea className="imp-input imp-text" aria-label="Schedule text" placeholder="Paste your schedule here..."
            value={text} onChange={(e) => setText(e.target.value)} />
        ) : (
          <label className="imp-drop">
            <input type="file" className="sr-only" accept={active.accept} onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            <strong>{file ? file.name : 'Choose a file'}</strong>
            <small>{file ? `${(file.size / 1048576).toFixed(1)} MB · tap to replace` : 'Tap to browse'}</small>
          </label>
        )}

        <button type="button" className="btn btn-primary" disabled={!canParse || parsing} onClick={parse}>
          {parsing ? 'Parsing...' : 'Parse Schedule with AI'}
        </button>
      </section>

      {error && <p className="form-error" role="alert">{error}</p>}

      {cards && (
        <section className="imp-card">
          <h2>Step 2: Review &amp; Verify</h2>
          <p className="muted">{visible.length} {visible.length === 1 ? 'class' : 'classes'} found. Tap any field to fix typos.</p>

          {visible.map((c) => (
            <div className="imp-class" key={c.key}>
              <div className="imp-row">
                <label className="imp-f"><span>Course code</span>
                  <input className="imp-input" value={c.courseCode} onChange={(e) => setCard(c.key, { courseCode: e.target.value })} /></label>
                <label className="imp-f"><span>Room</span>
                  <input className="imp-input" value={c.room} onChange={(e) => setCard(c.key, { room: e.target.value })} /></label>
                <button type="button" className="imp-trash" aria-label={`Remove ${c.courseCode || c.title}`}
                  onClick={() => setCard(c.key, { removed: true })}>&times;</button>
              </div>
              <label className="imp-f"><span>Course title</span>
                <input className="imp-input" value={c.title} onChange={(e) => setCard(c.key, { title: e.target.value })} /></label>
              <div className="imp-row">
                <label className="imp-f"><span>Days</span>
                  <input className="imp-input" value={c.days} onChange={(e) => setCard(c.key, { days: e.target.value })} /></label>
                <label className="imp-f"><span>Start</span>
                  <input type="time" className="imp-input" value={c.start} onChange={(e) => setCard(c.key, { start: e.target.value })} /></label>
                <label className="imp-f"><span>End</span>
                  <input type="time" className="imp-input" value={c.end} onChange={(e) => setCard(c.key, { end: e.target.value })} /></label>
              </div>
              {(c.start < '07:00' || c.end > '22:00') && (
                <p className="imp-warn">This time is outside the grid (7 AM - 10 PM), so it won't show on the calendar.</p>
              )}
            </div>
          ))}

          <label className="imp-replace-toggle">
            <input
              type="checkbox"
              checked={replaceExisting}
              onChange={(e) => setReplaceExisting(e.target.checked)}
              disabled={saving}
            />
            <span>
              <strong>Replace existing classes</strong> in this schedule{' '}
              <span className="muted">(manual Study &amp; Personal blocks are always kept)</span>
            </span>
          </label>

          <button type="button" className="btn imp-confirm" disabled={!visible.length || saving} onClick={confirmAll}>
            {saving ? 'Saving...' : 'Confirm All & Add to Grid'}
          </button>
          <p className="muted imp-foot">Nothing is added or replaced on your grid until you confirm.</p>
        </section>
      )}
    </main>
  )
}