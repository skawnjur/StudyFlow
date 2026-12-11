import { request } from './client'

export const listNotes = (blockId) => request(`/api/blocks/${blockId}/notes`)
export const addNote = (blockId, content, completed = false) =>
  request(`/api/blocks/${blockId}/notes`, { method: 'POST', body: { content, completed } })
export const toggleNote = (noteId) => request(`/api/notes/${noteId}/toggle`, { method: 'PUT' })
export const deleteNote = (noteId) => request(`/api/notes/${noteId}`, { method: 'DELETE' })

export const listReminders = (blockId) => request(`/api/blocks/${blockId}/reminders`)
export const addReminder = (blockId, offsetMinutes) =>
  request(`/api/blocks/${blockId}/reminders`, { method: 'POST', body: { offsetMinutes } })
export const updateReminder = (id, offsetMinutes) =>
  request(`/api/reminders/${id}`, { method: 'PUT', body: { offsetMinutes } })
export const deleteReminder = (id) => request(`/api/reminders/${id}`, { method: 'DELETE' })