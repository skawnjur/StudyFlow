// StudyFlow Service Worker — Web Push reception, notification display, and safe click routing.

self.addEventListener('install', () => {
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim())
})

function parsePushPayload(event) {
  const defaults = {
    userId: null,
    reminderId: null,
    blockId: null,
    title: 'StudyFlow Reminder',
    body: 'You have an upcoming scheduled block.',
    tag: 'studyflow-reminder',
    url: '/',
    startsAt: null,
    offsetMinutes: null,
    anchor: 'START',
    blockType: null,
  }

  if (!event.data) return defaults

  let parsed
  try {
    parsed = event.data.json()
  } catch {
    try {
      const text = event.data.text()
      if (text && text.trim()) {
        return { ...defaults, body: text.trim() }
      }
    } catch {
      return defaults
    }
    return defaults
  }

  if (!parsed || typeof parsed !== 'object') return defaults

  return {
    userId: typeof parsed.userId === 'number' ? parsed.userId : null,
    reminderId: parsed.reminderId ?? null,
    blockId: parsed.blockId ?? null,
    title: typeof parsed.title === 'string' && parsed.title.trim() ? parsed.title.trim() : defaults.title,
    body: typeof parsed.body === 'string' && parsed.body.trim() ? parsed.body.trim() : defaults.body,
    tag: typeof parsed.tag === 'string' && parsed.tag.trim() ? parsed.tag.trim() : defaults.tag,
    url: sanitizeUrl(parsed.url),
    startsAt: typeof parsed.startsAt === 'string' ? parsed.startsAt : null,
    offsetMinutes: typeof parsed.offsetMinutes === 'number' ? parsed.offsetMinutes : null,
    anchor: typeof parsed.anchor === 'string' && parsed.anchor.trim() ? parsed.anchor.trim().toUpperCase() : 'START',
    blockType: typeof parsed.blockType === 'string' && parsed.blockType.trim() ? parsed.blockType.trim().toUpperCase() : null,
  }
}

function isSilentClassEnd(payload) {
  if (!payload) return false
  return payload.blockType === 'CLASS' && payload.anchor === 'END'
}

// Start (0m START) and non-class end (0m END) reminders stay on screen until tapped.
// CLASS END reminders display as silent pop-ups without sound or vibration.
// Early heads-up reminders and test pushes stay as normal notifications.
function isStickyReminder(payload) {
  if (!payload || isSilentClassEnd(payload)) return false
  return payload.offsetMinutes === 0 && (payload.blockId != null || payload.reminderId != null)
}

// Allow only safe relative paths or same-origin URLs; everything else falls back to '/'.
function sanitizeUrl(rawUrl) {
  if (typeof rawUrl !== 'string' || !rawUrl.trim()) return '/'
  const trimmed = rawUrl.trim()
  if (trimmed.startsWith('//')) return '/'
  try {
    const resolved = new URL(trimmed, self.location.origin)
    if (resolved.origin !== self.location.origin) return '/'
    if (resolved.protocol !== 'http:' && resolved.protocol !== 'https:') return '/'
    return `${resolved.pathname}${resolved.search}${resolved.hash}` || '/'
  } catch {
    return '/'
  }
}

self.addEventListener('push', (event) => {
  const payload = parsePushPayload(event)
  const silent = isSilentClassEnd(payload)
  const sticky = isStickyReminder(payload)

  const notificationOptions = {
    body: payload.body,
    icon: '/icon-192.png',
    badge: '/icon-192.png',
    tag: payload.tag,
    renotify: true,
    requireInteraction: sticky,
    silent,
    data: {
      url: payload.url,
      userId: payload.userId,
      blockId: payload.blockId,
      reminderId: payload.reminderId,
      startsAt: payload.startsAt,
      offsetMinutes: payload.offsetMinutes,
      anchor: payload.anchor,
      blockType: payload.blockType,
      title: payload.title,
      body: payload.body,
      tag: payload.tag,
    },
  }
  // Browsers throw TypeError if both `silent: true` and `vibrate` are passed together.
  if (!silent) {
    notificationOptions.vibrate = sticky ? [500, 200, 500, 200, 500] : [200, 100, 200]
  }

  event.waitUntil(
    Promise.all([
      // Always display a visible notification to strictly honor userVisibleOnly: true.
      self.registration.showNotification(payload.title, notificationOptions),
      self.clients
        .matchAll({ type: 'window', includeUncontrolled: true })
        .then((windowClients) => {
          for (const client of windowClients) {
            if (client.visibilityState === 'visible') {
              client.postMessage({ type: 'REMINDER_PUSH', payload })
            }
          }
        })
        .catch(() => {
          // Ignore client messaging failures so push handling never rejects.
        }),
    ]),
  )
})

self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const notifData = event.notification?.data || {}
  const targetPath = sanitizeUrl(notifData.url)
  const targetUrl = new URL(targetPath, self.location.origin).href

  event.waitUntil(
    self.clients
      .matchAll({ type: 'window', includeUncontrolled: true })
      .then((windowClients) => {
        for (const client of windowClients) {
          try {
            const clientUrl = new URL(client.url)
            if (clientUrl.origin === self.location.origin && 'focus' in client) {
              if (isStickyReminder(notifData)) {
                client.postMessage({ type: 'REMINDER_PUSH', payload: notifData })
              }
              return client.focus()
            }
          } catch {
            // Skip malformed client URLs
          }
        }
        if (self.clients.openWindow) {
          return self.clients.openWindow(targetUrl)
        }
        return undefined
      }),
  )
})
