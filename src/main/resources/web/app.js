(() => {
  const state = {
    events: [],
    eventId: null,
    seats: [],
    selected: new Set(),
  };

  const el = {
    eventList: document.getElementById("event-list"),
    eventCount: document.getElementById("event-count"),
    mapTitle: document.getElementById("map-title"),
    mapSubtitle: document.getElementById("map-subtitle"),
    seatMap: document.getElementById("seat-map"),
    selectionLine: document.getElementById("selection-line"),
    name: document.getElementById("name"),
    email: document.getElementById("email"),
    phone: document.getElementById("phone"),
    bookingId: document.getElementById("bookingId"),
    method: document.getElementById("method"),
    instrument: document.getElementById("instrument"),
    log: document.getElementById("log"),
    notifications: document.getElementById("notifications"),
    toast: document.getElementById("toast"),
  };

  function log(message) {
    const stamp = new Date().toLocaleTimeString();
    el.log.textContent += `[${stamp}] ${message}\n`;
    el.log.scrollTop = el.log.scrollHeight;
  }

  function toast(message, type = "ok") {
    el.toast.hidden = false;
    el.toast.className = `toast ${type}`;
    el.toast.textContent = message;
    clearTimeout(toast._timer);
    toast._timer = setTimeout(() => {
      el.toast.hidden = true;
    }, 4200);
  }

  async function api(path, options = {}) {
    const response = await fetch(path, {
      headers: { "Content-Type": "application/json", ...(options.headers || {}) },
      ...options,
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      const err = new Error(data.error || `Request failed (${response.status})`);
      err.code = data.errorCode || "HTTP";
      throw err;
    }
    return data;
  }

  function customerPayload() {
    return {
      name: el.name.value.trim(),
      email: el.email.value.trim(),
      phone: el.phone.value.trim(),
    };
  }

  async function refreshEvents(keepSelection = true) {
    const data = await api("/api/events");
    state.events = data.events || [];
    el.eventCount.textContent = String(state.events.length);
    el.eventList.innerHTML = "";

    if (!state.events.length) {
      el.eventList.innerHTML = "<p class='muted'>No upcoming events.</p>";
      return;
    }

    if (!keepSelection || !state.events.some((e) => e.id === state.eventId)) {
      state.eventId = state.events[0].id;
    }

    for (const event of state.events) {
      const button = document.createElement("button");
      button.type = "button";
      button.className = `event-card${event.id === state.eventId ? " active" : ""}`;
      button.innerHTML = `
        <strong>${escapeHtml(event.title)}</strong>
        <span>${escapeHtml(event.venue)} · ${escapeHtml(event.city)} · ${escapeHtml(event.status)}</span>
        <span>${escapeHtml(event.category)} · capacity ${event.capacity}</span>
        <span>${escapeHtml(event.id)}</span>`;
      button.addEventListener("click", () => {
        state.eventId = event.id;
        state.selected.clear();
        refreshEvents(true).then(loadSeats);
      });
      el.eventList.appendChild(button);
    }
  }

  async function loadSeats() {
    if (!state.eventId) {
      return;
    }
    const data = await api(`/api/seats?eventId=${encodeURIComponent(state.eventId)}`);
    state.seats = data.seats || [];
    const event = data.event || {};
    const counts = data.counts || {};
    el.mapTitle.textContent = event.title || "Seat map";
    el.mapSubtitle.textContent =
      `${event.id || ""} · AVAILABLE ${counts.AVAILABLE || 0} · HELD ${counts.HELD || 0} · BOOKED ${counts.BOOKED || 0}`;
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

    el.seatMap.innerHTML = "";
    for (const [section, rows] of bySection) {
      const block = document.createElement("div");
      block.className = "section-block";
      const title = document.createElement("h3");
      title.className = "section-title";
      title.textContent = `Section ${section}`;
      block.appendChild(title);

      for (const [row, seats] of rows) {
        seats.sort((a, b) => a.number - b.number);
        const rowEl = document.createElement("div");
        rowEl.className = "seat-row";
        const label = document.createElement("span");
        label.className = "row-label";
        label.textContent = row;
        rowEl.appendChild(label);

        for (const seat of seats) {
          const button = document.createElement("button");
          button.type = "button";
          const selected = state.selected.has(seat.id);
          const klass = selected ? "SELECTED" : seat.status;
          button.className = `seat ${klass}`;
          button.textContent = `${seat.row}${seat.number}`;
          button.title = `${seat.label} · ${seat.tier} · ${seat.status}`;
          if (seat.status !== "AVAILABLE" && !selected) {
            button.disabled = true;
          } else if (seat.status === "AVAILABLE" || selected) {
            button.addEventListener("click", () => {
              if (state.selected.has(seat.id)) {
                state.selected.delete(seat.id);
              } else {
                state.selected.add(seat.id);
              }
              renderSeatMap();
              updateSelectionLine();
            });
          }
          rowEl.appendChild(button);
        }
        block.appendChild(rowEl);
      }
      el.seatMap.appendChild(block);
    }
  }

  function updateSelectionLine() {
    if (!state.selected.size) {
      el.selectionLine.textContent = "No seats selected";
      return;
    }
    const labels = [...state.selected].map((id) => {
      const seat = state.seats.find((s) => s.id === id);
      return seat ? seat.label : id;
    });
    el.selectionLine.textContent = `Selected ${labels.length}: ${labels.join(", ")}`;
  }

  async function refreshNotifications() {
    const data = await api("/api/notifications");
    const notes = data.notifications || [];
    if (!notes.length) {
      el.notifications.innerHTML = "<p class='muted'>(no notifications yet)</p>";
      return;
    }
    el.notifications.innerHTML = notes
      .slice()
      .reverse()
      .map(
        (n) => `<div class="notify-item">
          <strong>[${escapeHtml(n.channel)}] ${escapeHtml(n.subject)}</strong>
          <span>${escapeHtml(n.recipient)} · booking ${escapeHtml(n.bookingId)}</span>
        </div>`
      )
      .join("");
  }

  async function refreshAll() {
    await refreshEvents(true);
    await loadSeats();
    await refreshNotifications();
  }

  async function holdSelected() {
    if (!state.eventId) {
      throw new Error("Select an event first");
    }
    if (!state.selected.size) {
      throw new Error("Select one or more available seats on the map first");
    }
    const seatIds = [...state.selected];
    const data = await api("/api/hold", {
      method: "POST",
      body: JSON.stringify({
        eventId: state.eventId,
        seatIds,
        ...customerPayload(),
      }),
    });
    el.bookingId.value = data.booking.id;
    state.selected.clear();
    log(`HELD ${data.booking.id} · ${data.booking.seatCount} seat(s) · ${data.booking.totalDisplay} · quote ${data.quote}`);
    toast(data.message || "Hold created");
    await refreshAll();
  }

  async function payConfirm() {
    const bookingId = el.bookingId.value.trim();
    if (!bookingId) {
      throw new Error("Enter a booking id (or hold seats first)");
    }
    const data = await api("/api/pay", {
      method: "POST",
      body: JSON.stringify({
        bookingId,
        method: el.method.value,
        instrumentRef: el.instrument.value.trim(),
      }),
    });
    log(`CONFIRMED ${data.booking.id} payment=${data.booking.paymentId || ""} status=${data.booking.status}`);
    toast(data.message || "Booking confirmed");
    await refreshAll();
  }

  async function declineDemo() {
    const data = await api("/api/demo/decline", {
      method: "POST",
      body: JSON.stringify({ eventId: state.eventId }),
    });
    el.bookingId.value = data.bookingId || "";
    log(`PAYMENT FAILED as expected: ${data.error}`);
    log(`Seat ${data.seatId} now ${data.seatStatus}`);
    toast(data.message || "Decline path OK", "ok");
    await refreshAll();
  }

  async function cancelBooking() {
    const bookingId = el.bookingId.value.trim();
    if (!bookingId) {
      throw new Error("Enter a booking id to cancel");
    }
    const data = await api("/api/cancel", {
      method: "POST",
      body: JSON.stringify({ bookingId, reason: "customer request" }),
    });
    log(`Cancelled ${data.booking.id} status=${data.booking.status}`);
    toast(data.message || "Cancelled");
    await refreshAll();
  }

  async function lookupBookings() {
    const email = el.email.value.trim();
    const data = await api(`/api/bookings?email=${encodeURIComponent(email)}`);
    const bookings = data.bookings || [];
    if (!bookings.length) {
      log(`No bookings for ${email}`);
      toast(`No bookings for ${email}`, "error");
      return;
    }
    el.bookingId.value = bookings[0].id;
    for (const booking of bookings) {
      log(`Booking ${booking.id} [${booking.status}] ${booking.seatCount} seat(s) ${booking.totalDisplay} ${booking.customerEmail}`);
    }
    toast(`Found ${bookings.length} booking(s)`);
  }

  async function expireHolds() {
    const data = await api("/api/expire", { method: "POST", body: "{}" });
    log(`Expired ${data.expired} hold(s)`);
    toast(data.message || "Expire done");
    await refreshAll();
  }

  async function runRace() {
    log("Starting 8-thread race...");
    const data = await api("/api/demo/race", {
      method: "POST",
      body: JSON.stringify({ eventId: state.eventId }),
    });
    const line = `RACE winners=${data.winners} losers=${data.losers}  (hold attempts=${data.holdAttempts} conflicts=${data.holdConflicts})`;
    log(line);
    log(`Contested seat: ${data.seatId}`);
    toast(line);
    await refreshAll();
  }

  async function runFullDemo() {
    log("Launching full scripted demo in a fresh temp DB...");
    const data = await api("/api/demo/full", { method: "POST", body: "{}" });
    for (const line of (data.log || "").split(/\r?\n/)) {
      if (line.trim()) {
        log(line);
      }
    }
    const highlights = (data.highlights || []).join("\n") || data.message;
    toast(highlights);
    await refreshAll();
  }

  function escapeHtml(value) {
    return String(value ?? "")
      .replaceAll("&", "&amp;")
      .replaceAll("<", "&lt;")
      .replaceAll(">", "&gt;")
      .replaceAll('"', "&quot;");
  }

  function bind(id, action) {
    document.getElementById(id).addEventListener("click", () => {
      Promise.resolve()
        .then(action)
        .catch((err) => {
          log(`Error [${err.code || "UI"}]: ${err.message}`);
          toast(err.message, "error");
        });
    });
  }

  bind("btn-refresh", refreshAll);
  bind("btn-hold", holdSelected);
  bind("btn-pay", payConfirm);
  bind("btn-decline", declineDemo);
  bind("btn-cancel", cancelBooking);
  bind("btn-lookup", lookupBookings);
  bind("btn-expire", expireHolds);
  bind("btn-race", runRace);
  bind("btn-full-demo", runFullDemo);
  bind("btn-refresh-notes", refreshNotifications);
  document.getElementById("btn-clear-log").addEventListener("click", () => {
    el.log.textContent = "";
  });

  refreshAll()
    .then(() => log("SeatWise browser UI ready. Same backend as console: catalog, booking locks, payments, notifications."))
    .catch((err) => {
      log(`Startup failed: ${err.message}`);
      toast(err.message, "error");
    });
})();
