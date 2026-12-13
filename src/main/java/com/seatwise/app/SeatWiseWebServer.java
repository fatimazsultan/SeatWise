package com.seatwise.app;

import com.seatwise.booking.Booking;
import com.seatwise.booking.BookingStatus;
import com.seatwise.booking.Customer;
import com.seatwise.catalog.Event;
import com.seatwise.catalog.EventStatus;
import com.seatwise.catalog.Seat;
import com.seatwise.catalog.SeatStatus;
import com.seatwise.catalog.SeatTier;
import com.seatwise.catalog.Section;
import com.seatwise.catalog.Venue;
import com.seatwise.common.Ids;
import com.seatwise.common.Money;
import com.seatwise.common.SeatWiseException;
import com.seatwise.notification.Notification;
import com.seatwise.payment.PaymentMethod;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

/**
 * Browser demo with separate User and Admin panels.
 * Flow: user holds seats → user submits payment details → admin approves payment → booked.
 */
public final class SeatWiseWebServer implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(SeatWiseWebServer.class.getName());
    private static final int DEFAULT_PORT = 8080;

    private final SeatWiseApp app;
    private final HttpServer server;
    private final int port;
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PendingPayment> pendingPayments = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RegisteredUser> registeredUsers = new ConcurrentHashMap<>();

    private SeatWiseWebServer(SeatWiseApp app, HttpServer server, int port) {
        this.app = app;
        this.server = server;
        this.port = port;
        seedUsers();
    }

    private void seedUsers() {
        registeredUsers.put("aisha@example.com", new RegisteredUser("Aisha Khan", "aisha@example.com"));
        registeredUsers.put("bilal@example.com", new RegisteredUser("Bilal Ahmed", "bilal@example.com"));
        registeredUsers.put("sara@example.com", new RegisteredUser("Sara Malik", "sara@example.com"));
    }

    public static SeatWiseWebServer start(Path databaseFile, int port) throws IOException {
        SeatWiseApp app = SeatWiseApp.open(AppConfig.interactive(databaseFile));
        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        SeatWiseWebServer web = new SeatWiseWebServer(app, http, port);
        web.registerRoutes();
        http.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "seatwise-web");
            thread.setDaemon(true);
            return thread;
        }));
        http.start();
        LOG.info(() -> "SeatWise web UI at http://localhost:" + port + "/");
        return web;
    }

    public static void launch(Path databaseFile, int port, boolean openBrowser) {
        try {
            SeatWiseWebServer web = start(databaseFile, port);
            String url = "http://localhost:" + web.port + "/";
            System.out.println("SeatWise browser UI: " + url);
            System.out.println("User login: any email  |  Admin login: role Admin + any email");
            System.out.println("Press Ctrl+C to stop.");
            if (openBrowser) {
                openInBrowser(url);
            }
            Runtime.getRuntime().addShutdownHook(new Thread(web::close, "seatwise-web-shutdown"));
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot start SeatWise web UI on port " + port, e);
        }
    }

    public static int defaultPort() {
        return DEFAULT_PORT;
    }

    public int port() {
        return port;
    }

    @Override
    public void close() {
        server.stop(0);
        app.close();
    }

    private void registerRoutes() {
        server.createContext("/", this::serveStatic);
        server.createContext("/api/health", exchange -> handle(exchange, "GET", ex -> health()));
        server.createContext("/api/login", exchange -> handle(exchange, "POST", this::login));
        server.createContext("/api/logout", exchange -> handle(exchange, "POST", this::logout));
        server.createContext("/api/me", exchange -> handle(exchange, "GET", this::me));
        server.createContext("/api/events", exchange -> handle(exchange, "GET", this::listEvents));
        server.createContext("/api/seats", exchange -> handle(exchange, "GET", this::listSeats));
        server.createContext("/api/request-booking", exchange -> handle(exchange, "POST", this::requestBooking));
        server.createContext("/api/submit-payment", exchange -> handle(exchange, "POST", this::submitPayment));
        server.createContext("/api/my-bookings", exchange -> handle(exchange, "GET", this::myBookings));
        server.createContext("/api/notifications", exchange -> handle(exchange, "GET", this::listNotifications));
        server.createContext("/api/users", exchange -> handleUsers(exchange));
        server.createContext("/api/admin/pending", exchange -> handle(exchange, "GET", this::adminPending));
        server.createContext("/api/admin/approve", exchange -> handle(exchange, "POST", this::adminApprove));
        server.createContext("/api/admin/reject", exchange -> handle(exchange, "POST", this::adminReject));
        server.createContext("/api/admin/events", exchange -> handle(exchange, "GET", this::adminListEvents));
        server.createContext("/api/admin/create-event", exchange -> handle(exchange, "POST", this::adminCreateEvent));
        server.createContext("/api/admin/remove-event", exchange -> handle(exchange, "POST", this::adminRemoveEvent));
    }

    private void handleUsers(HttpExchange exchange) throws IOException {
        if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            handle(exchange, "GET", this::listUsers);
        } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            handle(exchange, "POST", this::addUser);
        } else {
            sendJson(exchange, 405, Map.of("error", "Method not allowed"));
        }
    }

    private void serveStatic(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, Map.of("error", "Method not allowed"));
            return;
        }
        String path = exchange.getRequestURI().getPath();
        if (path == null || path.isBlank() || "/".equals(path)) {
            path = "/index.html";
        }
        if (path.contains("..") || path.startsWith("/api")) {
            sendJson(exchange, 404, Map.of("error", "Not found"));
            return;
        }
        String resource = "/web" + path;
        try (InputStream in = SeatWiseWebServer.class.getResourceAsStream(resource)) {
            if (in == null) {
                sendJson(exchange, 404, Map.of("error", "Not found"));
                return;
            }
            byte[] bytes = in.readAllBytes();
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", contentType(path));
            headers.set("Cache-Control", "no-cache");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    private Object health() {
        return Map.of("ok", true, "product", "SeatWise", "events", app.events().listUpcoming().size());
    }

    private Object login(HttpExchange exchange) throws IOException {
        Map<String, Object> body = readBody(exchange);
        String roleRaw = JsonSupport.text(body, "role").toUpperCase(Locale.ROOT);
        String email = JsonSupport.text(body, "email").trim().toLowerCase(Locale.ROOT);
        String name = JsonSupport.text(body, "name").trim();
        if (!"USER".equals(roleRaw) && !"ADMIN".equals(roleRaw)) {
            roleRaw = "USER";
        }
        if (email.isBlank()) {
            email = "ADMIN".equals(roleRaw) ? "admin@seatwise.demo" : "user@seatwise.demo";
        }
        if (!email.contains("@")) {
            email = email + "@seatwise.demo";
        }
        if (name.isBlank()) {
            int at = email.indexOf('@');
            name = at > 0 ? email.substring(0, at) : ("ADMIN".equals(roleRaw) ? "Admin" : "User");
        }
        if ("USER".equals(roleRaw)) {
            registeredUsers.putIfAbsent(email, new RegisteredUser(name, email));
        }
        String token = Ids.next("SESS");
        Session session = new Session(token, roleRaw, email, name);
        sessions.put(token, session);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("token", token);
        payload.put("role", roleRaw);
        payload.put("email", email);
        payload.put("name", name);
        payload.put("message", "Logged in as " + roleRaw);
        return payload;
    }

    private Object logout(HttpExchange exchange) {
        Session session = optionalSession(exchange);
        if (session != null && session.token() != null && !session.token().isBlank()) {
            sessions.remove(session.token());
        }
        return Map.of("ok", true);
    }

    private Object me(HttpExchange exchange) {
        Session session = requireSession(exchange);
        return Map.of("role", session.role(), "email", session.email(), "name", session.name());
    }

    private Object listEvents(HttpExchange exchange) {
        requireSession(exchange);
        List<Map<String, Object>> events = new ArrayList<>();
        for (Event event : app.events().listUpcoming()) {
            events.add(eventJson(event));
        }
        return Map.of("events", events);
    }

    private Object listSeats(HttpExchange exchange) {
        requireSession(exchange);
        String eventId = query(exchange, "eventId");
        if (eventId.isBlank()) {
            throw new SeatWiseException("WEB", "eventId query parameter is required");
        }
        Event event = app.events().getById(eventId);
        Map<String, SeatStatus> statuses = app.inventory().snapshot(eventId);
        List<Map<String, Object>> seats = new ArrayList<>();
        for (Seat seat : app.events().seatsOf(eventId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", seat.id());
            row.put("section", seat.section());
            row.put("row", seat.row());
            row.put("number", seat.number());
            row.put("tier", seat.tier().name());
            row.put("label", seat.label());
            row.put("status", statuses.getOrDefault(seat.id(), SeatStatus.AVAILABLE).name());
            seats.add(row);
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        for (Map.Entry<SeatStatus, Integer> entry : app.inventory().counts(eventId).entrySet()) {
            counts.put(entry.getKey().name(), entry.getValue());
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", eventJson(event));
        payload.put("seats", seats);
        payload.put("counts", counts);
        return payload;
    }

    private Object requestBooking(HttpExchange exchange) throws IOException {
        Session session = requireRole(exchange, "USER");
        Map<String, Object> body = readBody(exchange);
        String eventId = JsonSupport.text(body, "eventId");
        List<String> seatIds = JsonSupport.stringList(body, "seatIds");
        if (seatIds.isEmpty()) {
            throw new SeatWiseException("WEB", "Select at least one seat");
        }
        String phone = JsonSupport.text(body, "phone");
        Customer customer = phone.isBlank()
                ? new Customer(session.name(), session.email())
                : new Customer(session.name(), session.email(), phone);
        Money quote = app.checkout().quote(eventId, seatIds);
        Booking held = app.checkout().hold(eventId, customer, seatIds);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("booking", bookingJson(held));
        payload.put("quote", quote.toPlainString());
        payload.put("message", "Seats held. Open payment and enter your details to request booking.");
        return payload;
    }

    private Object submitPayment(HttpExchange exchange) throws IOException {
        Session session = requireRole(exchange, "USER");
        Map<String, Object> body = readBody(exchange);
        String bookingId = JsonSupport.text(body, "bookingId");
        String methodRaw = JsonSupport.text(body, "method").toUpperCase(Locale.ROOT);
        String instrument = JsonSupport.text(body, "instrumentRef");
        if (bookingId.isBlank()) {
            throw new SeatWiseException("WEB", "bookingId is required");
        }
        if (instrument.isBlank()) {
            throw new SeatWiseException("WEB", "Enter payment details (card / wallet / account)");
        }
        PaymentMethod method;
        try {
            method = PaymentMethod.valueOf(methodRaw);
        } catch (IllegalArgumentException ex) {
            throw new SeatWiseException("WEB", "Payment method must be CARD, WALLET, or BANK_TRANSFER");
        }
        Booking booking = app.bookings().getById(bookingId);
        if (booking.status() != BookingStatus.HELD) {
            throw new SeatWiseException("WEB", "Only held seats can be paid for (status " + booking.status() + ")");
        }
        if (!booking.customer().email().equalsIgnoreCase(session.email())) {
            throw new SeatWiseException("AUTH", "This hold belongs to another user");
        }
        pendingPayments.put(bookingId, new PendingPayment(bookingId, method, instrument, session.email()));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("booking", bookingJson(booking));
        payload.put("message", "Payment details submitted. Waiting for admin to approve payment.");
        return payload;
    }

    private Object listUsers(HttpExchange exchange) {
        List<Map<String, Object>> users = new ArrayList<>();
        for (RegisteredUser user : registeredUsers.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", user.name());
            row.put("email", user.email());
            users.add(row);
        }
        users.sort((a, b) -> String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name"))));
        return Map.of("users", users);
    }

    private Object addUser(HttpExchange exchange) throws IOException {
        Map<String, Object> body = readBody(exchange);
        String name = JsonSupport.text(body, "name");
        String email = JsonSupport.text(body, "email").trim().toLowerCase(Locale.ROOT);
        if (name.isBlank()) {
            throw new SeatWiseException("WEB", "User name is required");
        }
        if (email.isBlank() || !email.contains("@")) {
            throw new SeatWiseException("WEB", "Valid user email is required");
        }
        if (registeredUsers.containsKey(email)) {
            throw new SeatWiseException("WEB", "User with this email already exists");
        }
        RegisteredUser user = new RegisteredUser(name, email);
        registeredUsers.put(email, user);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", user.name());
        row.put("email", user.email());
        return Map.of("user", row, "message", "User added. They can login with this email.");
    }

    private Object myBookings(HttpExchange exchange) {
        Session session = requireRole(exchange, "USER");
        List<Map<String, Object>> bookings = new ArrayList<>();
        for (Booking booking : app.bookings().findByCustomerEmail(session.email())) {
            bookings.add(bookingJson(booking));
        }
        return Map.of("bookings", bookings);
    }

    private Object listNotifications(HttpExchange exchange) {
        Session session = requireSession(exchange);
        String email = session.email();
        List<Map<String, Object>> notes = new ArrayList<>();
        boolean adminAll = session.isAdmin() && "1".equals(query(exchange, "all"));
        for (Notification note : app.notifications().all()) {
            boolean mine = note.recipient().equalsIgnoreCase(email);
            if (!mine && !adminAll) {
                continue;
            }
            notes.add(notificationJson(note));
        }
        return Map.of("notifications", notes);
    }

    private Object adminPending(HttpExchange exchange) {
        requireRole(exchange, "ADMIN");
        List<Map<String, Object>> pending = new ArrayList<>();
        for (Booking booking : app.bookings().findAll()) {
            if (booking.status() == BookingStatus.HELD) {
                pending.add(bookingJson(booking));
            }
        }
        return Map.of("pending", pending);
    }

    private Object adminApprove(HttpExchange exchange) throws IOException {
        requireRole(exchange, "ADMIN");
        Map<String, Object> body = readBody(exchange);
        String bookingId = JsonSupport.text(body, "bookingId");
        PendingPayment payment = pendingPayments.get(bookingId);
        if (payment == null) {
            throw new SeatWiseException("WEB",
                    "User has not submitted payment details yet. Wait until status is PAYMENT_PENDING.");
        }
        Booking confirmed = app.checkout().payAndConfirm(bookingId, payment.method(), payment.instrumentRef());
        pendingPayments.remove(bookingId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("booking", bookingJson(confirmed));
        payload.put("message", "Payment approved. Seat booked and user notified.");
        return payload;
    }

    private Object adminReject(HttpExchange exchange) throws IOException {
        requireRole(exchange, "ADMIN");
        Map<String, Object> body = readBody(exchange);
        String bookingId = JsonSupport.text(body, "bookingId");
        pendingPayments.remove(bookingId);
        Booking cancelled = app.bookings().cancel(bookingId, "Payment / booking rejected by admin");
        return Map.of("booking", bookingJson(cancelled), "message", "Rejected. Seats released.");
    }

    private Object adminListEvents(HttpExchange exchange) {
        requireRole(exchange, "ADMIN");
        List<Map<String, Object>> events = new ArrayList<>();
        for (Event event : app.events().listAll()) {
            events.add(eventJson(event));
        }
        return Map.of("events", events);
    }

    private Object adminCreateEvent(HttpExchange exchange) throws IOException {
        requireRole(exchange, "ADMIN");
        Map<String, Object> body = readBody(exchange);
        String title = JsonSupport.text(body, "title");
        String category = JsonSupport.text(body, "category");
        String venueName = JsonSupport.text(body, "venue");
        String city = JsonSupport.text(body, "city");
        String description = JsonSupport.text(body, "description");
        if (title.isBlank()) {
            throw new SeatWiseException("WEB", "Event title is required");
        }
        if (category.isBlank()) {
            category = "General";
        }
        if (venueName.isBlank()) {
            venueName = "Main Venue";
        }
        if (city.isBlank()) {
            city = "Lahore";
        }
        if (description.isBlank()) {
            description = "Created from SeatWise admin panel.";
        }
        Instant now = Instant.now();
        Event event = Event.builder()
                .id(Ids.next("EV"))
                .title(title)
                .description(description)
                .category(category)
                .venue(new Venue(Ids.next("VN"), venueName, city))
                .startsAt(now.plus(Duration.ofDays(45)))
                .salesOpenAt(now.minus(Duration.ofDays(1)))
                .addSection(new Section("VIP", SeatTier.VIP, 2, 6, Money.of("8000")))
                .addSection(new Section("Standard", SeatTier.STANDARD, 3, 8, Money.of("2500")))
                .build();
        app.events().create(event);
        app.events().publish(event.id());
        app.bookings().loadInventory(event.id());
        return Map.of("event", eventJson(app.events().getById(event.id())),
                "message", "Event added and published.");
    }

    private Object adminRemoveEvent(HttpExchange exchange) throws IOException {
        requireRole(exchange, "ADMIN");
        Map<String, Object> body = readBody(exchange);
        String eventId = JsonSupport.text(body, "eventId");
        Event event = app.events().getById(eventId);
        if (event.status() == EventStatus.CANCELLED) {
            throw new SeatWiseException("WEB", "Event is already removed");
        }
        Event cancelled = app.events().cancel(eventId);
        return Map.of("event", eventJson(cancelled), "message", "Event removed (cancelled).");
    }

    private Session requireSession(HttpExchange exchange) {
        Session session = optionalSession(exchange);
        if (session == null) {
            throw new SeatWiseException("AUTH", "Please login first");
        }
        return session;
    }

    private Session requireRole(HttpExchange exchange, String role) {
        Session session = requireSession(exchange);
        if (!session.role().equals(role)) {
            throw new SeatWiseException("AUTH", "This action requires " + role + " login");
        }
        return session;
    }

    private Session optionalSession(HttpExchange exchange) {
        String token = headerOrQuery(exchange, "X-Session-Token", "token");
        Session existing = token.isBlank() ? null : sessions.get(token);
        return existing != null ? existing : restoreSession(exchange, token);
    }

    /** Demo fallback: the browser may keep role/email after a server restart. */
    private Session restoreSession(HttpExchange exchange, String token) {
        String role = headerOrQuery(exchange, "X-Role", "role").toUpperCase(Locale.ROOT);
        String email = headerOrQuery(exchange, "X-Email", "email").toLowerCase(Locale.ROOT);
        String name = headerOrQuery(exchange, "X-Name", "name");
        boolean validRole = "USER".equals(role) || "ADMIN".equals(role);
        if (!validRole || email.isBlank()) {
            return null;
        }
        if (name.isBlank()) {
            name = email.contains("@") ? email.substring(0, email.indexOf('@')) : "Guest";
        }
        String restored = token.isBlank() ? Ids.next("SESS") : token;
        Session session = new Session(restored, role, email, name);
        sessions.put(restored, session);
        return session;
    }

    private static String headerOrQuery(HttpExchange exchange, String header, String queryKey) {
        String value = exchange.getRequestHeaders().getFirst(header);
        if (value != null && !value.isBlank()) {
            return value.trim();
        }
        return query(exchange, queryKey);
    }

    private Map<String, Object> eventJson(Event event) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", event.id());
        row.put("title", event.title());
        row.put("description", event.description());
        row.put("category", event.category());
        row.put("status", event.status().name());
        row.put("venue", event.venue().name());
        row.put("city", event.venue().city());
        row.put("startsAt", event.startsAt().toString());
        row.put("capacity", event.capacity());
        return row;
    }

    private Map<String, Object> bookingJson(Booking booking) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", booking.id());
        row.put("eventId", booking.eventId());
        row.put("status", booking.status().name());
        row.put("seatIds", booking.seatIds());
        row.put("seatCount", booking.seatCount());
        row.put("totalAmount", booking.totalAmount().toPlainString());
        row.put("totalDisplay", booking.totalAmount().toString());
        row.put("customerName", booking.customer().name());
        row.put("customerEmail", booking.customer().email());
        row.put("paymentId", booking.paymentId().orElse(null));
        row.put("expiresAt", booking.expiresAt().map(Object::toString).orElse(null));
        row.put("createdAt", booking.createdAt().toString());
        PendingPayment payment = pendingPayments.get(booking.id());
        boolean paymentSubmitted = payment != null && booking.status() == BookingStatus.HELD;
        row.put("paymentSubmitted", paymentSubmitted);
        if (paymentSubmitted) {
            row.put("paymentMethod", payment.method().name());
            row.put("paymentInstrumentMasked", maskInstrument(payment.instrumentRef()));
        }
        String statusLabel;
        if (booking.status() == BookingStatus.CONFIRMED) {
            statusLabel = "BOOKED";
        } else if (booking.status() == BookingStatus.HELD && paymentSubmitted) {
            statusLabel = "PAYMENT_PENDING";
        } else if (booking.status() == BookingStatus.HELD) {
            statusLabel = "HELD";
        } else {
            statusLabel = booking.status().name();
        }
        row.put("statusLabel", statusLabel);
        return row;
    }

    private static String maskInstrument(String instrument) {
        if (instrument == null || instrument.length() < 4) {
            return "****";
        }
        return "****" + instrument.substring(instrument.length() - 4);
    }

    private Map<String, Object> notificationJson(Notification note) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", note.id());
        row.put("bookingId", note.bookingId());
        row.put("channel", note.channel().name());
        row.put("recipient", note.recipient());
        row.put("subject", note.subject());
        row.put("body", note.body());
        row.put("sentAt", note.sentAt().toString());
        row.put("delivered", note.delivered());
        return row;
    }

    private void handle(HttpExchange exchange, String method, ApiHandler handler) throws IOException {
        if (!method.equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, Map.of("error", "Method not allowed"));
            return;
        }
        // The page is served from this same server, so no cross-origin access is needed or allowed.
        // Requiring a JSON content type stops other websites from posting to the local server.
        if ("POST".equals(method) && !isJson(exchange)) {
            sendJson(exchange, 415, Map.of("error", "Content-Type must be application/json"));
            return;
        }
        try {
            Object payload = handler.handle(exchange);
            sendJson(exchange, 200, payload);
        } catch (SeatWiseException ex) {
            int status = "AUTH".equals(ex.errorCode()) ? 401 : 400;
            sendJson(exchange, status, Map.of("error", ex.getMessage(), "errorCode", ex.errorCode()));
        } catch (IllegalArgumentException ex) {
            sendJson(exchange, 400, Map.of("error", ex.getMessage(), "errorCode", "BAD_REQUEST"));
        } catch (Exception ex) {
            LOG.warning(() -> "Web API failure: " + ex.getMessage());
            sendJson(exchange, 500, Map.of(
                    "error", ex.getMessage() == null ? "Internal error" : ex.getMessage(),
                    "errorCode", "INTERNAL"));
        }
    }

    private static boolean isJson(HttpExchange exchange) {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        return type != null && type.toLowerCase(Locale.ROOT).startsWith("application/json");
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = JsonSupport.stringify(payload).getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static Map<String, Object> readBody(HttpExchange exchange) throws IOException {
        String raw = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (raw.isBlank()) {
            return Map.of();
        }
        return JsonSupport.parseObject(raw);
    }

    private static String query(HttpExchange exchange, String key) {
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null || raw.isBlank()) {
            return "";
        }
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(key)) {
                return java.net.URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8).trim();
            }
        }
        return "";
    }

    private static String contentType(String path) {
        if (path.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (path.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (path.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        return "application/octet-stream";
    }

    private static void openInBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Exception ignored) {
            // fall through
        }
        try {
            new ProcessBuilder("open", url).start();
        } catch (IOException ignored) {
            System.out.println("Open this URL manually: " + url);
        }
    }

    private record Session(String token, String role, String email, String name) {
        boolean isAdmin() {
            return "ADMIN".equals(role);
        }
    }

    private record PendingPayment(String bookingId, PaymentMethod method, String instrumentRef, String email) {
    }

    private record RegisteredUser(String name, String email) {
    }

    @FunctionalInterface
    private interface ApiHandler {
        Object handle(HttpExchange exchange) throws Exception;
    }
}
