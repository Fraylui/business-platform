// Keeps the screens on the device so the counter opens without internet, and shows the alerts the server pushes.
// API answers are never kept here: the counter saves what it needs on its own, per person and business.
const STATIC = "static-v1";
const PAGES = "pages-v1";
// Old builds leave files behind; only the most recent ones are kept so a small phone never fills up.
const STATIC_LIMIT = 400;

function trim(store) {
  return store.keys().then((keys) => Promise.all(keys.slice(0, Math.max(0, keys.length - STATIC_LIMIT)).map((key) => store.delete(key))));
}

self.addEventListener("install", () => self.skipWaiting());

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((names) => Promise.all(names.filter((name) => name !== STATIC && name !== PAGES).map((name) => caches.delete(name))))
      .then(() => self.clients.claim()),
  );
});

// The page hands over the files it loaded before this worker was watching.
self.addEventListener("message", (event) => {
  if (event.origin && event.origin !== self.location.origin) return;
  if (event.data?.type !== "keep" || !Array.isArray(event.data.urls)) return;
  const urls = event.data.urls.filter((url) => typeof url === "string" && url.startsWith(self.location.origin) && !url.includes("/api/"));
  event.waitUntil(
    Promise.all(
      urls.map((url) =>
        fetch(url, { credentials: "same-origin" })
          .then((response) => {
            if (!response.ok) return undefined;
            const cache = new URL(url).pathname.startsWith("/_next/static/") ? STATIC : PAGES;
            return caches.open(cache).then((store) => store.put(new URL(url).pathname.startsWith("/_next/static/") ? url : pageKey(url), response));
          })
          .catch(() => undefined),
      ),
    ),
  );
});

function pageKey(url) {
  return new URL(url).pathname;
}

self.addEventListener("fetch", (event) => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin || url.pathname.startsWith("/api/")) return;

  // Built files never change under the same name: the saved copy is always right.
  if (url.pathname.startsWith("/_next/static/")) {
    event.respondWith(
      caches.open(STATIC).then((store) =>
        store.match(request).then(
          (saved) =>
            saved ||
            fetch(request).then((response) => {
              if (response.ok) store.put(request, response.clone()).then(() => trim(store));
              return response;
            }),
        ),
      ),
    );
    return;
  }

  // Screens come fresh from the network; without it, the last copy of the same screen, or the counter.
  if (request.mode === "navigate") {
    event.respondWith(
      fetch(request)
        .then((response) => {
          if (response.ok) {
            const copy = response.clone();
            caches.open(PAGES).then((store) => store.put(url.pathname, copy));
          }
          return response;
        })
        .catch(() =>
          caches.open(PAGES).then((store) =>
            store.match(url.pathname).then((saved) => saved || store.match("/")).then((saved) => saved || Response.error()),
          ),
        ),
    );
  }
});

self.addEventListener("push", (event) => {
  let message = { title: "Tienes un aviso", body: "Abre el sistema para verlo.", url: "/avisos" };
  try {
    message = { ...message, ...event.data.json() };
  } catch {
    // A push without a readable body still tells the person to look.
  }
  event.waitUntil(
    self.registration.showNotification(message.title, { body: message.body, icon: "/icon.svg", badge: "/icon.svg", data: { url: message.url } }),
  );
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  // Only screens of this same site open from a notification.
  const target = new URL(event.notification.data?.url ?? "/avisos", self.location.origin);
  const url = target.origin === self.location.origin ? target.href : self.location.origin + "/avisos";
  event.waitUntil(
    self.clients.matchAll({ type: "window", includeUncontrolled: true }).then((windows) => {
      const open = windows.find((client) => client.url.startsWith(self.location.origin));
      if (open) return open.navigate(url).then((client) => client?.focus());
      return self.clients.openWindow(url);
    }),
  );
});
