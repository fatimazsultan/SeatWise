(() => {
  const state = {
    token: localStorage.getItem("seatwise_token") || "",
    role: localStorage.getItem("seatwise_role") || "",
    email: localStorage.getItem("seatwise_email") || "",
    name: localStorage.getItem("seatwise_name") || "",
    eventId: null,
    seats: [],
    selected: new Set(),
    knownConfirmed: new Set(),
    pollTimer: null,
  };

  const $ = (id) => document.getElementById(id);

  function toast(message, type = "ok") {
    const el = $("toast");
    el.hidden = false;
    el.className = `toast ${type}`;
    el.textContent = message;
    clearTimeout(toast._t);
    toast._t = setTimeout(() => {
      el.hidden = true;
    }, 4000);
  }

  function saveSession(data) {
    state.token = data.token || "";
    state.role = data.role;
    state.email = data.email;
    state.name = data.name;
    localStorage.setItem("seatwise_token", state.token);
    localStorage.setItem("seatwise_role", data.role);
    localStorage.setItem("seatwise_email", data.email);
    localStorage.setItem("seatwise_name", data.name);
  }

  function clearSession() {
    state.token = "";
    state.role = "";
    state.email = "";
    state.name = "";
    ["seatwise_token", "seatwise_role", "seatwise_email", "seatwise_name"].forEach((k) =>
      localStorage.removeItem(k)
    );
  }

  async function api(path, options = {}) {
    const headers = {
      "Content-Type": "application/json",
      ...(options.headers || {}),
    };
    if (state.token) {
      headers["X-Session-Token"] = state.token;
    }
    if (state.role) {
      headers["X-Role"] = state.role;
    }
    if (state.email) {
      headers["X-Email"] = state.email;
    }
    if (state.name) {
      headers["X-Name"] = state.name;
    }
    const response = await fetch(path, { ...options, headers });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      const err = new Error(data.error || `Request failed (${response.status})`);
      err.code = data.errorCode || "HTTP";
      throw err;
    }
    return data;
  }

  function escapeHtml(value) {
    return String(value ?? "")
      .replaceAll("&", "&amp;")
      .replaceAll("<", "&lt;")
      .replaceAll(">", "&gt;")
      .replaceAll('"', "&quot;");
  }

  function showLogin() {
    stopPolling();
    document.body.classList.remove("in-app");
    document.body.classList.add("on-login");
    $("login-view").hidden = false;
    $("app-view").hidden = true;
    $("booked-banner").hidden = true;
    $("user-panel").hidden = true;
    $("admin-panel").hidden = true;
    window.location.hash = "#login";
  }

  function showApp() {
    document.body.classList.remove("on-login");
    document.body.classList.add("in-app");
    $("login-view").hidden = true;
    $("app-view").hidden = false;
    $("role-eyebrow").textContent = state.role === "ADMIN" ? "Admin panel" : "User panel";
    $("session-line").textContent = `${state.name} · ${state.email} · ${state.role}`;
    const isUser = state.role === "USER";
    $("user-panel").hidden = !isUser;
    $("admin-panel").hidden = isUser;
    window.location.hash = isUser ? "#user" : "#admin";
    if (isUser) {
      refreshUser()
        .then(startPolling)
        .catch((err) => toast(err.message, "error"));
    } else {
      refreshAdmin().catch((err) => toast(err.message, "error"));
    }
  }

  function startPolling() {
    stopPolling();
    state.pollTimer = setInterval(() => {
      refreshUserQuiet().catch(() => {});
    }, 3000);
  }

  function stopPolling() {
    if (state.pollTimer) {
      clearInterval(state.pollTimer);
      state.pollTimer = null;
    }
  }

  async function refreshUserQuiet() {
    await loadMyBookings(true);
    await loadUserNotifications();
  }

  async function refreshUser() {
    await loadUserEvents();
    if (state.eventId) {
      await loadSeats();
    }
    await loadMyBookings(false);
    await loadUserNotifications();
  }

  async function refreshAdmin() {
    await loadPending();
    await loadAdminEvents();
  }

  async function doLogin(role) {
    let name = ($("login-name").value || "").trim();
    let email = ($("login-email").value || "").trim();
    if (role === "ADMIN") {
      if (!name || name === "Aisha Khan") {
        name = "Admin";
      }
      if (!email || email === "aisha@example.com") {
        email = "admin@seatwise.demo";
      }
    } else {
      if (!name) {
        name = "Aisha Khan";
      }
      if (!email) {
        email = "aisha@example.com";
      }
    }
    const data = await api("/api/login", {
      method: "POST",
      body: JSON.stringify({ role, email, name }),
    });
    saveSession(data);
    toast(`Welcome, ${data.name}`);
    showApp();
  }

  async function loadUserEvents() {
    const data = await api("/api/events");
    const events = data.events || [];
    $("user-event-count").textContent = String(events.length);
    const list = $("user-event-list");
    list.innerHTML = "";
    if (!events.length) {
      list.innerHTML = "<p class='muted'>No published events yet.</p>";
      return;
    }
    if (!events.some((e) => e.id === state.eventId)) {
      state.eventId = events[0].id;
      state.selected.clear();
    }
    for (const event of events) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `event-card${event.id === state.eventId ? " active" : ""}`;
      btn.innerHTML = `<strong>${escapeHtml(event.title)}</strong>
        <span>${escapeHtml(event.venue)} · ${escapeHtml(event.city)}</span>
        <span>${escapeHtml(event.category)} · ${event.capacity} seats</span>`;
      btn.addEventListener("click", () => {
        state.eventId = event.id;
        state.selected.clear();
        loadUserEvents().then(loadSeats);
      });
      list.appendChild(btn);
    }
    await loadSeats();
  }

  async function loadSeats() {
    if (!state.eventId) {
      return;
    }
    const data = await api(`/api/seats?eventId=${encodeURIComponent(state.eventId)}`);
    state.seats = data.seats || [];
    const event = data.event || {};
    const counts = data.counts || {};
    $("map-title").textContent = event.title || "Seat map";
    $("map-subtitle").textContent =
      `AVAILABLE ${counts.AVAILABLE || 0} · pending ${counts.HELD || 0} · booked ${counts.BOOKED || 0}`;
    renderSeatMap();
    updateSelectionLine();
  }

  function renderSeatMap() {
    const bySection = new Map();
    for (const seat of state.seats) {
      if (!bySection.has(seat.section)) {
        bySection.set(seat.section, new Map());
      }
      const rows = bySection.get(seat.section);
      if (!rows.has(seat.row)) {
        rows.set(seat.row, []);
      }
      rows.get(seat.row).push(seat);
    }
    const map = $("seat-map");
    map.innerHTML = "";
    for (const [section, rows] of bySection) {
      const block = document.createElement("div");
      block.className = "section-block";
      block.innerHTML = `<h3 class="section-title">Section ${escapeHtml(section)}</h3>`;
      for (const [row, seats] of rows) {
        seats.sort((a, b) => a.number - b.number);
        const rowEl = document.createElement("div");
        rowEl.className = "seat-row";
        rowEl.innerHTML = `<span class="row-label">${escapeHtml(row)}</span>`;
        for (const seat of seats) {
          const button = document.createElement("button");
          button.type = "button";
          const selected = state.selected.has(seat.id);
          button.className = `seat ${selected ? "SELECTED" : seat.status}`;
          button.textContent = `${seat.row}${seat.number}`;
          button.title = `${seat.label} · ${seat.status}`;
          if (seat.status === "AVAILABLE" || selected) {
            button.addEventListener("click", () => {
              if (state.selected.has(seat.id)) {
                state.selected.delete(seat.id);
              } else {
                state.selected.add(seat.id);
              }
              renderSeatMap();
              updateSelectionLine();
            });
          } else {
            button.disabled = true;
          }
          rowEl.appendChild(button);
        }
        block.appendChild(rowEl);
      }
      map.appendChild(block);
    }
  }

  function updateSelectionLine() {
    if (!state.selected.size) {
      $("selection-line").textContent = "No seats selected";
      return;
    }
    const labels = [...state.selected].map((id) => {
      const seat = state.seats.find((s) => s.id === id);
      return seat ? seat.label : id;
    });
    $("selection-line").textContent = `Selected ${labels.length}: ${labels.join(", ")}`;
  }

  async function requestBooking() {
    if (!state.eventId) {
      throw new Error("Select an event first");
    }
    if (!state.selected.size) {
      throw new Error("Select one or more available seats");
    }
    const data = await api("/api/request-booking", {
      method: "POST",
      body: JSON.stringify({
        eventId: state.eventId,
        seatIds: [...state.selected],
      }),
    });
    state.selected.clear();
    toast(data.message || "Request sent — waiting for admin");
    await refreshUser();
  }

  async function loadMyBookings(quiet) {
    const data = await api("/api/my-bookings");
    const bookings = data.bookings || [];
    const box = $("my-bookings");
    if (!bookings.length) {
      box.innerHTML = "<p class='muted'>No requests yet.</p>";
      return;
    }
    box.innerHTML = bookings
      .map((b) => {
        const label = b.statusLabel || b.status;
        if (label === "BOOKED" || b.status === "CONFIRMED") {
          maybeAnnounceBooked(b, quiet);
        }
        return `<div class="item-card">
          <strong>${escapeHtml(b.id)}</strong>
          <span>${escapeHtml(b.totalDisplay)} · ${b.seatCount} seat(s)</span>
          <span class="status-pill ${escapeHtml(label)}">${escapeHtml(label)}</span>
        </div>`;
      })
      .join("");
  }

  function maybeAnnounceBooked(booking, quiet) {
    if (state.knownConfirmed.has(booking.id)) {
      return;
    }
    state.knownConfirmed.add(booking.id);
    const banner = $("booked-banner");
    $("booked-banner-text").textContent = ` Booking ${booking.id} is confirmed. Your seat is booked.`;
    banner.hidden = false;
    toast(quiet ? "Seat booked — admin approved your request." : "Your seat is booked! Admin approved your request.");
  }

  async function loadUserNotifications() {
    const data = await api("/api/notifications");
    const notes = (data.notifications || []).slice().reverse();
    const box = $("user-notifications");
    if (!notes.length) {
      box.innerHTML = "<p class='muted'>No notifications yet.</p>";
      return;
    }
    box.innerHTML = notes
      .map(
        (n) => `<div class="notify-item">
        <strong>${escapeHtml(n.subject)}</strong>
        <span>${escapeHtml(n.body)}</span>
      </div>`
      )
      .join("");
  }

  async function loadPending() {
    const data = await api("/api/admin/pending");
    const pending = data.pending || [];
    $("pending-count").textContent = String(pending.length);
    const box = $("pending-list");
    if (!pending.length) {
      box.innerHTML = "<p class='muted'>No pending requests.</p>";
      return;
    }
    box.innerHTML = "";
    for (const b of pending) {
      const card = document.createElement("div");
      card.className = "item-card";
      card.innerHTML = `<strong>${escapeHtml(b.customerName)} · ${escapeHtml(b.customerEmail)}</strong>
        <span>Booking ${escapeHtml(b.id)} · ${escapeHtml(b.totalDisplay)}</span>
        <span>${b.seatCount} seat(s) · event ${escapeHtml(b.eventId)}</span>
        <span class="status-pill WAITING_APPROVAL">WAITING APPROVAL</span>
        <div class="item-actions"></div>`;
      const actions = card.querySelector(".item-actions");
      const approve = document.createElement("button");
      approve.type = "button";
      approve.className = "btn tiny solid";
      approve.textContent = "Approve / book";
      approve.addEventListener("click", () =>
        run(async () => {
          const res = await api("/api/admin/approve", {
            method: "POST",
            body: JSON.stringify({ bookingId: b.id }),
          });
          toast(res.message || "Approved — user notified");
          await refreshAdmin();
        })
      );
      const reject = document.createElement("button");
      reject.type = "button";
      reject.className = "btn tiny warn";
      reject.textContent = "Reject";
      reject.addEventListener("click", () =>
        run(async () => {
          const res = await api("/api/admin/reject", {
            method: "POST",
            body: JSON.stringify({ bookingId: b.id }),
          });
          toast(res.message || "Rejected");
          await refreshAdmin();
        })
      );
      actions.append(approve, reject);
      box.appendChild(card);
    }
  }

  async function loadAdminEvents() {
    const data = await api("/api/admin/events");
    const events = data.events || [];
    const box = $("admin-event-list");
    if (!events.length) {
      box.innerHTML = "<p class='muted'>No events.</p>";
      return;
    }
    box.innerHTML = "";
    for (const event of events) {
      const card = document.createElement("div");
      card.className = "item-card";
      card.innerHTML = `<strong>${escapeHtml(event.title)}</strong>
        <span>${escapeHtml(event.venue)} · ${escapeHtml(event.city)} · ${escapeHtml(event.status)}</span>
        <span>${escapeHtml(event.id)}</span>
        <div class="item-actions"></div>`;
      if (event.status !== "CANCELLED") {
        const remove = document.createElement("button");
        remove.type = "button";
        remove.className = "btn tiny warn";
        remove.textContent = "Remove event";
        remove.addEventListener("click", () =>
          run(async () => {
            const res = await api("/api/admin/remove-event", {
              method: "POST",
              body: JSON.stringify({ eventId: event.id }),
            });
            toast(res.message || "Event removed");
            await refreshAdmin();
          })
        );
        card.querySelector(".item-actions").appendChild(remove);
      }
      box.appendChild(card);
    }
  }

  function run(action) {
    Promise.resolve()
      .then(action)
      .catch((err) => toast(err.message || String(err), "error"));
  }

  $("login-form").addEventListener("submit", (e) => {
    e.preventDefault();
    run(() => doLogin($("login-role").value));
  });

  $("login-role").addEventListener("change", () => {
    if ($("login-role").value === "ADMIN") {
      $("login-name").value = "Admin";
      $("login-email").value = "admin@seatwise.demo";
    } else {
      $("login-name").value = "Aisha Khan";
      $("login-email").value = "aisha@example.com";
    }
  });

  $("btn-user-login").addEventListener("click", () => {
    $("login-role").value = "USER";
    $("login-name").value = "Aisha Khan";
    $("login-email").value = "aisha@example.com";
    run(() => doLogin("USER"));
  });

  $("btn-admin-login").addEventListener("click", () => {
    $("login-role").value = "ADMIN";
    $("login-name").value = "Admin";
    $("login-email").value = "admin@seatwise.demo";
    run(() => doLogin("ADMIN"));
  });

  $("btn-logout").addEventListener("click", () => {
    run(async () => {
      try {
        await api("/api/logout", { method: "POST", body: "{}" });
      } catch (_) {
        /* ignore */
      }
      clearSession();
      showLogin();
    });
  });

  $("btn-refresh").addEventListener("click", () => {
    run(async () => {
      if (state.role === "USER") {
        await refreshUser();
      } else {
        await refreshAdmin();
      }
      toast("Refreshed");
    });
  });

  $("btn-request").addEventListener("click", () => run(requestBooking));

  $("create-event-form").addEventListener("submit", (e) => {
    e.preventDefault();
    run(async () => {
      const res = await api("/api/admin/create-event", {
        method: "POST",
        body: JSON.stringify({
          title: $("ev-title").value.trim(),
          category: $("ev-category").value.trim(),
          venue: $("ev-venue").value.trim(),
          city: $("ev-city").value.trim(),
          description: $("ev-desc").value.trim(),
        }),
      });
      $("create-event-form").reset();
      $("ev-category").value = "Music";
      $("ev-venue").value = "Alhamra Hall";
      $("ev-city").value = "Lahore";
      toast(res.message || "Event added");
      await refreshAdmin();
    });
  });

  // Always start on login page so demo is one click.
  clearSession();
  showLogin();
})();
