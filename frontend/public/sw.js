// Shows the alerts the server pushes and opens the screen that solves them. It keeps no cache: the app always loads fresh.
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
