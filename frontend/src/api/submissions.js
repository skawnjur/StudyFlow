import { request } from './client'

export function uploadSchedule(scheduleId, file) {
  const form = new FormData()
  form.append('file', file)
  return request(`/api/schedules/${scheduleId}/submit/upload`, { method: 'POST', form })
}

export function submitText(scheduleId, text) {
  return request(`/api/schedules/${scheduleId}/submit`, {
    method: 'POST',
    body: { inputFormat: 'TEXT', filePathOrText: text },
  })
}

export function verifyBlock(blockId) {
  return request(`/api/blocks/${blockId}/verify`, { method: 'PUT' })
}