// Web push for Expense Tracker. The Cloud Function sends data-only messages
// ({ title, body, bookId, txId }); this shows them when the site isn't in front.
self.addEventListener('push', (event) => {
  let data = {}
  try { data = (event.data && event.data.json().data) || {} } catch { /* not JSON */ }
  event.waitUntil((async () => {
    const open = await self.clients.matchAll({ type: 'window', includeUncontrolled: true })
    if (open.some((c) => c.visibilityState === 'visible')) return // the open page already shows it
    await self.registration.showNotification(data.title || 'Expense Tracker', {
      body: data.body || '', icon: '/logo.svg', badge: '/logo.svg', tag: data.txId, data: { bookId: data.bookId },
    })
  })())
})

// Take control of open tabs right away, so a notification click can steer them.
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()))

self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const bookId = event.notification.data && event.notification.data.bookId
  const url = bookId ? `/?book=${encodeURIComponent(bookId)}` : '/'
  event.waitUntil((async () => {
    const open = await self.clients.matchAll({ type: 'window', includeUncontrolled: true })
    const existing = open.find((c) => new URL(c.url).origin === self.location.origin)
    if (existing) {
      await existing.focus()
      try { return await existing.navigate(url) } catch { /* tab not controlled by this worker */ }
    }
    return self.clients.openWindow(url)
  })())
})
