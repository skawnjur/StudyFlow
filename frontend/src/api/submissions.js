import { request } from './client'

export function uploadSchedule(scheduleId, file, { previewOnly = true, replaceExisting = true } = {}) {
  const form = new FormData()
  form.append('file', file)
  const query = new URLSearchParams({
    previewOnly: String(previewOnly),
    replaceExisting: String(replaceExisting),
  }).toString()
  return request(`/api/schedules/${scheduleId}/submit/upload?${query}`, { method: 'POST', form })
}

export function submitText(scheduleId, text, { previewOnly = true, replaceExisting = true } = {}) {
  const query = new URLSearchParams({
    previewOnly: String(previewOnly),
    replaceExisting: String(replaceExisting),
  }).toString()
  return request(`/api/schedules/${scheduleId}/submit?${query}`, {
    method: 'POST',
    body: { inputFormat: 'TEXT', filePathOrText: text },
  })
}

export function confirmImport(scheduleId, blocks, replaceExisting = true) {
  return request(`/api/schedules/${scheduleId}/import/confirm`, {
    method: 'POST',
    body: { replaceExisting, blocks },
  })
}

export function verifyBlock(blockId) {
  return request(`/api/blocks/${blockId}/verify`, { method: 'PUT' })
}