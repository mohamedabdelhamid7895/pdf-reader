// Raise VERSION whenever you change any file, so phones pick up the new copy.
const VERSION = 'v1';
const FILES = ['./', 'pdf.js', 'pdf.worker.js', 'manifest.webmanifest', 'icon-192.png', 'icon-512.png'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(VERSION).then(c => c.addAll(FILES.map(f => new Request(f, { cache: 'reload' })))).then(() => self.skipWaiting()));
});
self.addEventListener('activate', e => {
  e.waitUntil((async () => {
    for (const k of await caches.keys()) if (/^v\d+$/.test(k) && k !== VERSION) await caches.delete(k);
    await self.clients.claim();
  })());
});

// Another app shared PDFs with us: keep them for the page, then open it.
async function receive(request) {
  try {
    const sent = (await request.formData()).getAll('pdf').filter(f => f instanceof File);
    const box = await caches.open('shared');
    await Promise.all(sent.map((f, i) => box.put('shared-file-' + Date.now() + '-' + i, new Response(f, { headers: { 'x-name': encodeURIComponent(f.name) } }))));
  } catch {}
  return Response.redirect(new URL('./?shared=1', self.registration.scope).href, 303);
}

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method === 'POST' && url.href === new URL('share', self.registration.scope).href) return e.respondWith(receive(e.request));
  if (e.request.method !== 'GET') return;
  const font = /^fonts\.(googleapis|gstatic)\.com$/.test(url.hostname);
  if (url.origin !== location.origin && !font) return;
  e.respondWith((async () => {
    const c = await caches.open(VERSION);
    const hit = e.request.mode === 'navigate' ? await c.match('./') : await c.match(e.request);
    if (hit) return hit;
    const r = await fetch(e.request);
    if (font && (r.ok || r.type === 'opaque')) c.put(e.request, r.clone());
    return r;
  })());
});
