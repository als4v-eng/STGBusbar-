const C="busbar-v115",A=["./","./index.html","./manifest.json","./icon-192.png","./icon-512.png","./icon-180.png","./pdfjs-bundle.js","./pdfjs-assets.js"];
self.addEventListener("install",e=>{e.waitUntil(caches.open(C).then(c=>Promise.all(A.map(u=>c.add(u).catch(()=>{})))));self.skipWaiting()});
self.addEventListener("activate",e=>e.waitUntil(caches.keys().then(k=>Promise.all(k.filter(x=>x!==C).map(x=>caches.delete(x)))).then(()=>self.clients.claim())));
self.addEventListener("fetch",e=>{const r=e.request;if(r.method!=="GET")return;
 if(r.mode==="navigate"){
  e.respondWith(Promise.race([fetch(r),new Promise((_,no)=>setTimeout(no,4000))]).then(res=>{if(res&&res.ok){const cp=res.clone();caches.open(C).then(c=>c.put(r,cp)).catch(()=>{})}return res}).catch(()=>caches.match(r,{ignoreSearch:true}).then(c=>c||caches.match("./index.html"))));
  return}
 e.respondWith(caches.match(r,{ignoreSearch:true}).then(c=>c||fetch(r).catch(()=>Response.error())))});
