import { ApiError, request } from './client'

// GET /api/push/vapid-public-key -> { configured, publicKey, error? }
export async function getVapidPublicKey() {
  try {
    const data = await request('/api/push/vapid-public-key')
    return {
      configured: Boolean(data?.configured && data?.publicKey),
      publicKey: data?.publicKey ?? '',
      error: data?.error ?? '',
    }
  } catch (err) {
    if (err instanceof ApiError && err.status === 503) {
      return {
        configured: false,
        publicKey: '',
        error: err.message || 'Web Push notifications are not configured',
      }
    }
    throw err
  }
}

// POST /api/users/{userId}/push-subscriptions
// payload: { endpoint, keys: { p256dh, auth }, timezone, userAgent }
export function savePushSubscription(userId, payload) {
  return request(`/api/users/${userId}/push-subscriptions`, {
    method: 'POST',
    body: payload,
  })
}

// DELETE /api/users/{userId}/push-subscriptions?endpoint=...
export function deletePushSubscription(userId, endpoint) {
  const query = new URLSearchParams({ endpoint }).toString()
  return request(`/api/users/${userId}/push-subscriptions?${query}`, {
    method: 'DELETE',
  })
}

// POST /api/users/{userId}/push-subscriptions/test -> PushDeliverySummary
export function sendTestPush(userId) {
  return request(`/api/users/${userId}/push-subscriptions/test`, {
    method: 'POST',
  })
}

// GET /api/schedules/{scheduleId}/reminders -> [Reminder]
export function listScheduleReminders(scheduleId) {
  return request(`/api/schedules/${scheduleId}/reminders`)
}
