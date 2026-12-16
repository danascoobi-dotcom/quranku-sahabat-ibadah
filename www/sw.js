const C='quranku-v2';
self.addEventListener('install',e=>{e.waitUntil(caches.open(C).then(c=>c.addAll(['./','./index.html','./shim.js','./manifest.json','./logo-512.png','./assets/index-fnmnn3e6.js','./assets/index-c4hpemmm.css','./assets/logo-mbpybszp.png','./data/daftar.js','./data/doa.js'])).then(()=>self.skipWaiting()))});
self.addEventListener('activate',e=>{e.waitUntil(self.clients.claim())});
self.addEventListener('fetch',e=>{if(e.request.method!=='GET')return;e.respondWith(caches.match(e.request).then(r=>r||fetch(e.request)))});
