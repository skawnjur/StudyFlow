import { request } from './client'

// GET /api/schedules/{scheduleId}/blocks -> [TimeBlock]
export function listBlocks(scheduleId) {
  return request(`/api/schedules/${scheduleId}/blocks`)
}

// POST /api/blocks  body: { scheduleID, blockType, courseCode, title, dayOfWeek,
//                           startTime "HH:mm:ss", endTime, roomLocation, priorityLevel, colorHex, verified }
export function createBlock(block) {
  return request('/api/blocks', { method: 'POST', body: block })
} 

// PUT /api/blocks/{blockId}  (backend ignores null fields, so we always send "" instead of null to clear a text field)
export function updateBlock(blockId, block) {
  return request(`/api/blocks/${blockId}`, { method: 'PUT', body: block })
}

// DELETE /api/blocks/{blockId} -> 204 (backend also removes the block's notes and reminders)
export function deleteBlock(blockId) {
  return request(`/api/blocks/${blockId}`, { method: 'DELETE' })
}

// GET /api/blocks/{blockId}/recovery-slots?fromDay=THU&fromTime=14:30&sameDayOnly=true
export function getRecoverySlots(blockId, fromDay, fromTime, sameDayOnly = false) {
  const params = new URLSearchParams({ fromDay })
  if (fromTime) params.set('fromTime', fromTime)
  if (sameDayOnly) params.set('sameDayOnly', 'true')
  return request(`/api/blocks/${blockId}/recovery-slots?${params.toString()}`)
}
