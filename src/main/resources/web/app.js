(() => {
  const state = {
    token: "",
    role: "",
    email: "",
    name: "",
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
  }

  function clearSession() {
    state.token = "";
    state.role = "";
    state.email = "";
    state.name = "";
  }

  async function api(path, options = {}) {
    const headers = {
      "Content-Type": "application/json",
      ...(options.headers || {}),
    };
    if (state.token) headers["X-Session-Token"] = state.token;
    if (state.role) headers["X-Role"] = state.role;
    if (state.email) headers["X-Email"] = state.email;
    if (state.name) headers["X-Name"] = state.name;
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
    $("payment-panel").hidden = true;
    window.location.hash = "#login";
    loadSavedUsers().catch(() => {});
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
      refreshUser().then(startPolling).catch((err) => toast(err.message, "error"));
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
    if (state.eventId) await loadSeats();
    await loadMyBookings(false);
    await loadUserNotifications();
  }

  async function refreshAdmin() {
    await loadPending();
    await loadAdminEvents();
    await loadAdminUsers();
  }

  async function loadSavedUsers() {
    const data = await api("/api/users");
    const select = $("saved-users");
    const current = select.value;
    select.innerHTML = '<option value="">— type name/email below —</option>';
    for (const user of data.users || []) {
      const opt = document.createElement("option");
      opt.value = user.email;
      opt.textContent = `${user.name} (${user.email})`;
      opt.dataset.name = user.name;
      select.appendChild(opt);
    }
    if (current) select.value = current;
  }

  async function addUser(name, email) {
    const res = await api("/api/users", {
      method: "POST",
      body: JSON.stringify({ name, email }),
    });
    toast(res.message || "User added");
    await loadSavedUsers();
    if (state.role === "ADMIN") {
      await loadAdminUsers();
    }
    return res;
  }

  async function doLogin(role) {
    let name = ($("login-name").value || "").trim();
    let email = ($("login-email").value || "").trim();
    if (role === "ADMIN") {
      if (!name || name === "Aisha Khan") name = "Admin";
      if (!email || email === "aisha@example.com") email = "admin@seatwise.demo";
    } else {
      if (!name) name = "Aisha Khan";
      if (!email) email = "aisha@example.com";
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
    if (!state.eventId) return;
    const data = await api(`/api/seats?eventId=${encodeURIComponent(state.eventId)}`);
    state.seats = data.seats || [];
    const event = data.event || {};
    const counts = data.counts || {};
    $("map-title").textContent = event.title || "Seat map";
    $("map-subtitle").textContent =
      `AVAILABLE ${counts.AVAILABLE || 0} · held ${counts.HELD || 0} · booked ${counts.BOOKED || 0}`;
    renderSeatMap();
    updateSelectionLine();
  }

  function renderSeatMap() {
    const bySection = new Map();
    for (const seat of state.seats) {
      if (!bySection.has(seat.section)) bySection.set(seat.section, new Map());
      const rows = bySection.get(seat.section);
      if (!rows.has(seat.row)) rows.set(seat.row, []);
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
              if (state.selected.has(seat.id)) state.selected.delete(seat.id);
              else state.selected.add(seat.id);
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

  function openPaymentPanel(booking) {
    $("payment-panel").hidden = false;
    $("pay-booking-id").value = booking.id;
    $("payment-booking-line").textContent =
      `Booking ${booking.id} · ${booking.totalDisplay} · ${booking.seatCount} seat(s)`;
    $("pay-instrument").value = "4242424242424242";
    $("pay-method").value = "CARD";
    updatePayLabel();
    $("payment-panel").scrollIntoView({ behavior: "smooth", block: "nearest" });
  }

  function updatePayLabel() {
    const method = $("pay-method").value;
    const label = $("pay-detail-label");
    if (method === "CARD") {
      label.firstChild.textContent = "Card number ";
      $("pay-instrument").placeholder = "4242424242424242";
    } else if (method === "WALLET") {
      label.firstChild.textContent = "Wallet id ";
      $("pay-instrument").placeholder = "wallet-account-id";
    } else {
      label.firstChild.textContent = "Bank account / IBAN ";
      $("pay-instrument").placeholder = "PK00XXXX000000";
    }
  }

  async function requestBooking() {
    if (!state.eventId) throw new Error("Select an event first");
    if (!state.selected.size) throw new Error("Select one or more available seats");
    const data = await api("/api/request-booking", {
      method: "POST",
      body: JSON.stringify({
        eventId: state.eventId,
        seatIds: [...state.selected],
      }),
    });
    state.selected.clear();
    toast(data.message || "Seats held");
    openPaymentPanel(data.booking);
    await refreshUser();
  }

  async function submitPayment(e) {
    e.preventDefault();
    const bookingId = $("pay-booking-id").value.trim();
    if (!bookingId) throw new Error("Hold seats first, then enter payment");
    const data = await api("/api/submit-payment", {
      method: "POST",
      body: JSON.stringify({
        bookingId,
        method: $("pay-method").value,
        instrumentRef: $("pay-instrument").value.trim(),
      }),
    });
    toast(data.message || "Payment submitted — waiting for admin");
    $("payment-panel").hidden = true;
    await refreshUser();
  }

  async function loadMyBookings(quiet) {
    const data = await api("/api/my-bookings");
    const bookings = data.bookings || [];
    const box = $("my-bookings");
    if (!bookings.length) {
      box.innerHTML = "<p class='muted'>No holds yet. Select seats and click Hold.</p>";
      return;
    }
    box.innerHTML = "";
    for (const b of bookings) {
      const label = b.statusLabel || b.status;
      if (label === "BOOKED" || b.status === "CONFIRMED") {
        maybeAnnounceBooked(b, quiet);
      }
      const card = document.createElement("div");
      card.className = "item-card";
      card.innerHTML = `<strong>${escapeHtml(b.id)}</strong>
        <span>${escapeHtml(b.totalDisplay)} · ${b.seatCount} seat(s)</span>
        <span class="status-pill ${escapeHtml(label)}">${escapeHtml(label)}</span>
        <div class="item-actions"></div>`;
      if (label === "HELD") {
        const payBtn = document.createElement("button");
        payBtn.type = "button";
        payBtn.className = "btn tiny accent";
        payBtn.textContent = "Enter payment";
        payBtn.addEventListener("click", () => openPaymentPanel(b));
        card.querySelector(".item-actions").appendChild(payBtn);
      }
      box.appendChild(card);
    }
  }

  function maybeAnnounceBooked(booking, quiet) {
    if (state.knownConfirmed.has(booking.id)) return;
    state.knownConfirmed.add(booking.id);
    $("booked-banner").hidden = false;
    $("booked-banner-text").textContent =
      ` Booking ${booking.id} is confirmed. Your seat is booked.`;
    toast(
      quiet
        ? "Seat booked — admin approved your payment."
        : "Your seat is booked! Admin approved your payment."
    );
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
      box.innerHTML = "<p class='muted'>No held seats / pending payments.</p>";
      return;
    }
    box.innerHTML = "";
    for (const b of pending) {
      const label = b.statusLabel || "HELD";
      const card = document.createElement("div");
      card.className = "item-card";
      const payInfo = b.paymentSubmitted
        ? `${escapeHtml(b.paymentMethod)} · ${escapeHtml(b.paymentInstrumentMasked)}`
        : "User has not entered payment yet";
      card.innerHTML = `<strong>${escapeHtml(b.customerName)} · ${escapeHtml(b.customerEmail)}</strong>
        <span>Booking ${escapeHtml(b.id)} · ${escapeHtml(b.totalDisplay)}</span>
        <span>${b.seatCount} seat(s) · ${payInfo}</span>
        <span class="status-pill ${escapeHtml(label)}">${escapeHtml(label)}</span>
        <div class="item-actions"></div>`;
      const actions = card.querySelector(".item-actions");
      if (b.paymentSubmitted) {
        const approve = document.createElement("button");
        approve.type = "button";
        approve.className = "btn tiny solid";
        approve.textContent = "Approve payment / book";
        approve.addEventListener("click", () =>
          run(async () => {
            const res = await api("/api/admin/approve", {
              method: "POST",
              body: JSON.stringify({ bookingId: b.id }),
            });
            toast(res.message || "Payment approved — seat booked");
            await refreshAdmin();
          })
        );
        actions.appendChild(approve);
      }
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
      actions.appendChild(reject);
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

  async function loadAdminUsers() {
    const data = await api("/api/users");
    const box = $("admin-user-list");
    const users = data.users || [];
    if (!users.length) {
      box.innerHTML = "<p class='muted'>No users yet.</p>";
      return;
    }
    box.innerHTML = users
      .map(
        (u) => `<div class="item-card">
        <strong>${escapeHtml(u.name)}</strong>
        <span>${escapeHtml(u.email)}</span>
      </div>`
      )
      .join("");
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
    const admin = $("login-role").value === "ADMIN";
    $("saved-user-wrap").hidden = admin;
    if (admin) {
      $("login-name").value = "Admin";
      $("login-email").value = "admin@seatwise.demo";
    }
  });

  $("saved-users").addEventListener("change", () => {
    const opt = $("saved-users").selectedOptions[0];
    if (!opt || !opt.value) return;
    $("login-role").value = "USER";
    $("login-email").value = opt.value;
    $("login-name").value = opt.dataset.name || opt.value;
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

  $("add-user-login-form").addEventListener("submit", (e) => {
    e.preventDefault();
    run(async () => {
      const name = $("new-user-name").value.trim();
      const email = $("new-user-email").value.trim();
      await addUser(name, email);
      $("login-role").value = "USER";
      $("login-name").value = name;
      $("login-email").value = email;
      $("new-user-name").value = "";
      $("new-user-email").value = "";
    });
  });

  $("add-user-admin-form").addEventListener("submit", (e) => {
    e.preventDefault();
    run(async () => {
      await addUser($("admin-new-user-name").value.trim(), $("admin-new-user-email").value.trim());
      $("add-user-admin-form").reset();
    });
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
      if (state.role === "USER") await refreshUser();
      else await refreshAdmin();
      toast("Refreshed");
    });
  });

  $("btn-request").addEventListener("click", () => run(requestBooking));
  $("payment-form").addEventListener("submit", (e) => run(() => submitPayment(e)));
  $("pay-method").addEventListener("change", updatePayLabel);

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

  clearSession();
  showLogin();
})();
