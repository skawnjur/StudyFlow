import { request } from './client'

// GET /api/users/{userId}/schedules -> [{ scheduleID, title, active, createdAt }]
export function listSchedules(userId) {
  return request(`/api/users/${userId}/schedules`)
}

// POST /api/users/{userId}/schedules  body { title }
// NOTE: the backend marks the new schedule active but does NOT deactivate the others,
// so we always call activateSchedule() right after to leave exactly one active schedule.
export async function createSchedule(userId, title) {
  const created = await request(`/api/users/${userId}/schedules`, {
    method: 'POST',
    body: { title },
  })
  await activateSchedule(created.scheduleID)
  return { ...created, active: true }
}

// PUT /api/schedules/{scheduleId}/activate  -> makes this one active and all of the user's others inactive
export function activateSchedule(scheduleId) {
  return request(`/api/schedules/${scheduleId}/activate`, { method: 'PUT' })
}

// DELETE /api/schedules/{scheduleId}  -> 204
export function deleteSchedule(scheduleId) {
  return request(`/api/schedules/${scheduleId}`, { method: 'DELETE' })
}
