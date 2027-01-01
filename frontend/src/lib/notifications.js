import { ApiError } from '../api/client'
import * as pushApi from '../api/push'

function getPushPrefKey(userId) {
  return `studyflow.pushAutoEnable.${userId}`
}

export function getPushAutoEnablePreference(userId) {
  if (userId == null) {
    return false
  }
  try {
    return localStorage.getItem(getPushPrefKey(userId)) === 'true'
  } catch {
    return false
  }
}

export function setPushAutoEnablePreference(userId, enabled) {
  if (userId == null) {
    return
  }
  try {
    localStorage.setItem(getPushPrefKey(userId), enabled ? 'true' : 'false')
  } catch {
    // Ignore storage errors (e.g. private browsing)
  }
}

function parseIosVersion(ua) {
  const match = ua.match(/OS (\d+)_(\d+)(?:_(\d+))?/i)
  if (!match) return null
  return {
    major: Number(match[1]),
    minor: Number(match[2]),
  }
}

export function detectNotificationCapabilities() {
  if (typeof window === 'undefined' || typeof navigator === 'undefined') {
    return {
      isSecureContext: false,
      hasNotification: false,
      hasServiceWorker: false,
      hasPushManager: false,
      isIos: false,
      isStandalone: false,
      iosVersion: null,
      iosTooOld: false,
      iosInstallRequired: false,
      supported: false,
    }
  }

  const ua = navigator.userAgent || ''
  const isIosDevice =
    /iPad|iPhone|iPod/i.test(ua) ||
    (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)
  const iosVersion = isIosDevice ? parseIosVersion(ua) : null
  const isStandalone = Boolean(
    window.matchMedia?.('(display-mode: standalone)')?.matches ||
      window.navigator.standalone === true,
  )

  const iosTooOld = Boolean(
    isIosDevice &&
      iosVersion &&
      (iosVersion.major < 16 || (iosVersion.major === 16 && iosVersion.minor < 4)),
  )

  const isSecureContext = Boolean(window.isSecureContext)
  const hasNotification = 'Notification' in window
  const hasServiceWorker = 'serviceWorker' in navigator
  const hasPushManager = 'PushManager' in window

  // On iOS 16.4+ (and modern iPadOS), Web Push is only exposed once installed to the Home Screen.
  const iosInstallRequired = Boolean(isIosDevice && !iosTooOld && !isStandalone && isSecureContext)
  const supported = Boolean(
    isSecureContext && hasNotification && hasServiceWorker && hasPushManager && !iosTooOld,
  )

  return {
    isSecureContext,
    hasNotification,
    hasServiceWorker,
    hasPushManager,
    isIos: isIosDevice,
    isStandalone,
    iosVersion,
    iosTooOld,
    iosInstallRequired,
    supported,
  }
}

export function getPermissionState(capabilities = detectNotificationCapabilities()) {
  if (capabilities.iosInstallRequired) return 'ios-install-required'
  if (!capabilities.supported) return 'unsupported'
  return window.Notification.permission
}

export function urlBase64ToUint8Array(base64String) {
  const cleaned = (base64String || '').trim()
  const padding = '='.repeat((4 - (cleaned.length % 4)) % 4)
  const base64 = (cleaned + padding).replace(/-/g, '+').replace(/_/g, '/')
  const rawData = window.atob(base64)
  const output = new Uint8Array(rawData.length)
  for (let i = 0; i < rawData.length; i += 1) {
    output[i] = rawData.charCodeAt(i)
  }
  return output
}

function arrayBufferToBase64Url(buffer) {
  if (!buffer) return ''
  const bytes = new Uint8Array(buffer)
  let binary = ''
  for (let i = 0; i < bytes.byteLength; i += 1) {
    binary += String.fromCharCode(bytes[i])
  }
  return window.btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function extractSubscriptionPayload(subscription) {
  const json = typeof subscription.toJSON === 'function' ? subscription.toJSON() : {}
  const p256dh = json.keys?.p256dh || arrayBufferToBase64Url(subscription.getKey?.('p256dh'))
  const auth = json.keys?.auth || arrayBufferToBase64Url(subscription.getKey?.('auth'))

  let timezone
  try {
    timezone = Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    timezone = 'UTC'
  }

  return {
    endpoint: subscription.endpoint,
    keys: { p256dh, auth },
    timezone,
    userAgent: navigator.userAgent || '',
  }
}

export async function registerServiceWorker() {
  if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) {
    return null
  }
  await navigator.serviceWorker.register('/sw.js', { scope: '/' })
  return navigator.serviceWorker.ready
}

export async function getExistingPushSubscription() {
  if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) {
    return null
  }
  try {
    const reg = await navigator.serviceWorker.getRegistration('/')
    if (!reg?.pushManager) return null
    return await reg.pushManager.getSubscription()
  } catch {
    return null
  }
}

async function createAndSaveSubscription(reg, userId, vapidPublicKey) {
  const applicationServerKey = urlBase64ToUint8Array(vapidPublicKey)
  let subscription = await reg.pushManager.getSubscription()

  if (!subscription) {
    subscription = await reg.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey,
    })
  }

  const payload = extractSubscriptionPayload(subscription)

  try {
    const saved = await pushApi.savePushSubscription(userId, payload)
    return { subscription, saved }
  } catch (err) {
    // Multi-user shared device safeguard: if this endpoint belongs to another account (409),
    // rotate the browser subscription locally and register the fresh endpoint for the current user.
    if (err instanceof ApiError && err.status === 409) {
      try {
        await subscription.unsubscribe()
      } catch {
        // Proceed to fresh subscription attempt
      }
      const freshSub = await reg.pushManager.subscribe({
        userVisibleOnly: true,
        applicationServerKey,
      })
      const freshPayload = extractSubscriptionPayload(freshSub)
      const saved = await pushApi.savePushSubscription(userId, freshPayload)
      return { subscription: freshSub, saved }
    }
    throw err
  }
}

// Must only be called from an explicit user gesture (button click).
export async function enableNotificationsForUser(userId) {
  const capabilities = detectNotificationCapabilities()
  if (capabilities.iosInstallRequired) {
    return {
      permission: 'ios-install-required',
      subscribed: false,
      vapidConfigured: null,
      message: 'Install StudyFlow to your Home Screen first to enable iOS notifications.',
    }
  }
  if (!capabilities.supported) {
    return {
      permission: 'unsupported',
      subscribed: false,
      vapidConfigured: null,
      message: capabilities.isSecureContext
        ? 'This browser does not support Web Push notifications.'
        : 'Notifications require HTTPS (or localhost).',
    }
  }

  let permission = window.Notification.permission
  if (permission === 'default') {
    permission = await window.Notification.requestPermission()
  }

  if (permission !== 'granted') {
    return {
      permission,
      subscribed: false,
      vapidConfigured: null,
      message:
        permission === 'denied'
          ? 'Notifications are blocked in your browser settings.'
          : 'Notification permission was dismissed.',
    }
  }

  const reg = await registerServiceWorker()
  const vapid = await pushApi.getVapidPublicKey()

  if (!vapid.configured) {
    return {
      permission: 'granted',
      subscribed: false,
      vapidConfigured: false,
      message: vapid.error || 'Background Web Push is not configured on the server; in-tab alerts remain active.',
    }
  }

  const { subscription } = await createAndSaveSubscription(reg, userId, vapid.publicKey)
  if (subscription) {
    setPushAutoEnablePreference(userId, true)
  }
  return {
    permission: 'granted',
    subscribed: Boolean(subscription),
    vapidConfigured: true,
    endpoint: subscription?.endpoint ?? null,
    message: 'Notifications are enabled for this device.',
  }
}

// Silent reconciliation on session start when permission is already 'granted' (never prompts).
export async function syncExistingSubscriptionForUser(userId) {
  const capabilities = detectNotificationCapabilities()
  const permission = getPermissionState(capabilities)

  if (permission !== 'granted') {
    return { permission, subscribed: false, vapidConfigured: null }
  }

  try {
    const reg = await registerServiceWorker()
    const vapid = await pushApi.getVapidPublicKey()
    if (!vapid.configured) {
      return { permission: 'granted', subscribed: false, vapidConfigured: false }
    }

    const existing = await reg?.pushManager?.getSubscription()
    if (!existing) {
      if (getPushAutoEnablePreference(userId)) {
        const { subscription } = await createAndSaveSubscription(reg, userId, vapid.publicKey)
        return {
          permission: 'granted',
          subscribed: Boolean(subscription),
          vapidConfigured: true,
          endpoint: subscription?.endpoint ?? null,
        }
      }
      return { permission: 'granted', subscribed: false, vapidConfigured: true }
    }

    const payload = extractSubscriptionPayload(existing)
    try {
      await pushApi.savePushSubscription(userId, payload)
      setPushAutoEnablePreference(userId, true)
      return { permission: 'granted', subscribed: true, vapidConfigured: true, endpoint: existing.endpoint }
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        // Endpoint belongs to another user on this shared device: unsubscribe locally so this user
        // does not silently receive another account's notifications.
        try {
          await existing.unsubscribe()
        } catch {
          // ignore
        }
        if (getPushAutoEnablePreference(userId)) {
          const { subscription } = await createAndSaveSubscription(reg, userId, vapid.publicKey)
          return {
            permission: 'granted',
            subscribed: Boolean(subscription),
            vapidConfigured: true,
            endpoint: subscription?.endpoint ?? null,
          }
        }
        return { permission: 'granted', subscribed: false, vapidConfigured: true }
      }
      throw err
    }
  } catch {
    return { permission: 'granted', subscribed: false, vapidConfigured: null }
  }
}

// Local-only unsubscribe helper (used on 401 auto-logout when JWT is expired).
// Unsubscribing locally causes the browser push service to return 410 Gone so the backend cleans up automatically.
export async function unsubscribeLocalPushSubscription() {
  const existing = await getExistingPushSubscription()
  if (!existing) return { unsubscribed: false }
  try {
    await existing.unsubscribe()
    return { unsubscribed: true }
  } catch {
    return { unsubscribed: false }
  }
}

// Safely removes the current device's push subscription from both the backend (for userId only)
// and the local browser PushManager concurrently so slow/offline networks never leave local pushes active.
export async function unsubscribeDeviceForUser(userId) {
  const existing = await getExistingPushSubscription()
  if (!existing) {
    return { unsubscribed: false }
  }

  const endpoint = existing.endpoint
  const tasks = [
    existing.unsubscribe().catch(() => {
      // Ignore local unsubscribe error
    }),
  ]
  if (userId && endpoint) {
    tasks.push(
      pushApi.deletePushSubscription(userId, endpoint).catch((err) => {
        // 404 (already removed) and 403 (belongs to another user) are safe to ignore when clearing this device.
        if (!(err instanceof ApiError) || (err.status !== 404 && err.status !== 403)) {
          // Local unsubscribe still runs in parallel so this device stops receiving pushes immediately.
        }
      }),
    )
  }

  await Promise.allSettled(tasks)
  return { unsubscribed: true }
}

// Always show local notifications via ServiceWorkerRegistration.showNotification().
// Never call `new Notification(...)` directly because mobile Chrome throws Illegal constructor.
export async function showLocalNotification({
  title,
  body,
  tag = 'studyflow-reminder',
  url = '/',
  blockId = null,
  reminderId = null,
  startsAt = null,
  sticky = false,
  silent = false,
}) {
  const capabilities = detectNotificationCapabilities()
  if (!capabilities.supported || window.Notification.permission !== 'granted') {
    return false
  }

  try {
    const reg = await registerServiceWorker()
    if (!reg || typeof reg.showNotification !== 'function') return false
    const options = {
      body: body || 'You have an upcoming scheduled block.',
      icon: '/icon-192.png',
      badge: '/icon-192.png',
      tag,
      renotify: true,
      requireInteraction: Boolean(sticky) && !silent,
      silent: Boolean(silent),
      data: { url, blockId, reminderId, startsAt },
    }
    // Browsers throw TypeError if both `silent: true` and `vibrate` are passed together.
    if (!silent) {
      options.vibrate = sticky ? [500, 200, 500, 200, 500] : [200, 100, 200]
    }
    await reg.showNotification(title || 'StudyFlow Reminder', options)
    return true
  } catch {
    return false
  }
}
