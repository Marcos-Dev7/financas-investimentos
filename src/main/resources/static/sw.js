const CACHE_NAME = 'financialfamily-shell-v5.3';

self.addEventListener('install', (event) => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  // Nunca intercepta chamadas de API/autenticação ou métodos não-GET
  if (event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;
  if (
    url.pathname.startsWith('/auth') ||
    url.pathname.startsWith('/despesas') ||
    url.pathname.startsWith('/saldos') ||
    url.pathname.startsWith('/calculos') ||
    url.pathname.startsWith('/familia') ||
    url.pathname.startsWith('/planejador') ||
    url.pathname.startsWith('/openfinance') ||
    url.pathname.startsWith('/investimentos') ||
    url.pathname.startsWith('/mensageria')
  ) {
    return;
  }
  event.respondWith(
    fetch(event.request).catch(() => caches.match(event.request))
  );
});
