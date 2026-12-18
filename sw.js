// 鏃ュ拰锛氱绾跨紦瀛樸€傚簲鐢ㄦ湰韬厛璧扮綉缁滐紙鏂逛究鏇存柊锛夛紝鏂綉鏃剁敤缂撳瓨锛涘ぉ姘旀帴鍙ｄ笉缂撳瓨銆?const CACHE = 'hiyori-v6';
const FILES = ['./', './index.html', './manifest.webmanifest', './icon-192.png', './icon-512.png', './icon-maskable.png', './apple-touch-icon.png'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(FILES)));
  self.skipWaiting();
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k)))));
  self.clients.claim();
});

self.addEventListener('fetch', e => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== location.origin) return;
  e.respondWith(
    // no-cache锛氭瘡娆￠兘鍚戞湇鍔″櫒纭鏈夋病鏈夋柊鐗堟湰锛岄伩鍏嶆祻瑙堝櫒缂撳瓨璁╂墜鏈轰竴鐩村仠鍦ㄦ棫鐗?    fetch(e.request, { cache: 'no-cache' })
      .then(r => { const copy = r.clone(); caches.open(CACHE).then(c => c.put(e.request, copy)); return r; })
      .catch(() => caches.match(e.request).then(r => r || caches.match('./index.html')))
  );
});
