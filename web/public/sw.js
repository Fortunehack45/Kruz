/* Kruz Web Service Worker — handles push notifications and deep-link clicks */
self.addEventListener('install', (event) => {
  event.waitUntil(self.skipWaiting());
});

self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim());
});

self.addEventListener('push', (event) => {
  if (!event.data) return;
  let data = {};
  try {
    data = event.data.json();
  } catch {
    data = { title: 'Kruz', body: event.data.text() };
  }
  const title = data.title || 'Kruz';
  const options = {
    body: data.body || '',
    icon: '/icon-512.png',
    badge: '/favicon-192.png',
    tag: data.tag || data.dedup_key || undefined,
    data: {
      url: data.url || (data.draft_id ? `/?composeDraft=${encodeURIComponent(data.draft_id)}` : '/'),
      draftId: data.draft_id || null,
      targetTab: data.target_tab || null,
      targetPostId: data.target_post_id || null,
    },
  };
  event.waitUntil(self.registration.showNotification(title, options));
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const data = (event.notification && event.notification.data) || {};
  let targetUrl = data.url || '/';
  if (data.draftId) {
    targetUrl = `/?composeDraft=${encodeURIComponent(String(data.draftId))}`;
  } else if (data.targetPostId) {
    targetUrl = `/post/${encodeURIComponent(String(data.targetPostId))}`;
  } else if (data.targetTab) {
    targetUrl = `/?tab=${encodeURIComponent(String(data.targetTab))}`;
  }

  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clientList) => {
      for (const client of clientList) {
        if ('focus' in client) {
          client.focus();
          client.postMessage({ type: 'KRUZ_NAVIGATE', url: targetUrl, data });
          return;
        }
      }
      if (self.clients.openWindow) {
        return self.clients.openWindow(targetUrl);
      }
      return undefined;
    }),
  );
});
