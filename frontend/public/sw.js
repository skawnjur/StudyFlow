// StudyFlow Service Worker — Web Push reception, notification display, and safe click routing.

self.addEventListener('install', () => {
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim())
})

function parsePushPayload(event) {
  const defaults = {
    reminderId: null,
    blockId: null,
    title: 'StudyFlow Reminder',
    body: 'You have an upcoming scheduled block.',
    tag: 'studyflow-reminder',
    url: '/',
    startsAt: null,
    offsetMinutes: null,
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
    reminderId: parsed.reminderId ?? null,
    blockId: parsed.blockId ?? null,
    title: typeof parsed.title === 'string' && parsed.title.trim() ? parsed.title.trim() : defaults.title,
    body: typeof parsed.body === 'string' && parsed.body.trim() ? parsed.body.trim() : defaults.body,
    tag: typeof parsed.tag === 'string' && parsed.tag.trim() ? parsed.tag.trim() : defaults.tag,
    url: sanitizeUrl(parsed.url),
    startsAt: typeof parsed.startsAt === 'string' ? parsed.startsAt : null,
    offsetMinutes: typeof parsed.offsetMinutes === 'number' ? parsed.offsetMinutes : null,
  }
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

  const notificationOptions = {
    body: payload.body,
    icon: '/icon-192.png',
    badge: '/icon-192.png',
    tag: payload.tag,
    renotify: true,
    silent: false,
    vibrate: [200, 100, 200],
    data: {
      url: payload.url,
      blockId: payload.blockId,
      reminderId: payload.reminderId,
      startsAt: payload.startsAt,
    },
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
  const targetPath = sanitizeUrl(event.notification?.data?.url)
  const targetUrl = new URL(targetPath, self.location.origin).href

  event.waitUntil(
    self.clients
      .matchAll({ type: 'window', includeUncontrolled: true })
      .then((windowClients) => {
        for (const client of windowClients) {
          try {
            const clientUrl = new URL(client.url)
            if (clientUrl.origin === self.location.origin && 'focus' in client) {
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
