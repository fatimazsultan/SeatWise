package com.seatwise.app;

import com.seatwise.booking.Booking;
import com.seatwise.booking.Customer;
import com.seatwise.catalog.Event;
import com.seatwise.catalog.Seat;
import com.seatwise.catalog.SeatStatus;
import com.seatwise.common.Money;
import com.seatwise.common.PaymentFailedException;
import com.seatwise.common.SeatUnavailableException;
import com.seatwise.common.SeatWiseException;
import com.seatwise.notification.Notification;
import com.seatwise.payment.PaymentMethod;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * Browser demo front-end. Serves a static SPA and a small JSON API over the same
 * {@link SeatWiseApp} services used by the console and Swing UI.
 */
public final class SeatWiseWebServer implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(SeatWiseWebServer.class.getName());
    private static final int DEFAULT_PORT = 8080;
    private static final int RACE_THREADS = 8;
    private static final long RACE_WAIT_SECONDS = 10;

    private final SeatWiseApp app;
    private final HttpServer server;
    private final int port;

    private SeatWiseWebServer(SeatWiseApp app, HttpServer server, int port) {
        this.app = app;
        this.server = server;
        this.port = port;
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
        server.createContext("/api/health", exchange -> handle(exchange, "GET", this::health));
        server.createContext("/api/events", exchange -> handle(exchange, "GET", this::listEvents));
        server.createContext("/api/seats", exchange -> handle(exchange, "GET", this::listSeats));
        server.createContext("/api/hold", exchange -> handle(exchange, "POST", this::holdSeats));
        server.createContext("/api/pay", exchange -> handle(exchange, "POST", this::payConfirm));
        server.createContext("/api/cancel", exchange -> handle(exchange, "POST", this::cancelBooking));
        server.createContext("/api/bookings", exchange -> handle(exchange, "GET", this::lookupBookings));
        server.createContext("/api/notifications", exchange -> handle(exchange, "GET", this::listNotifications));
        server.createContext("/api/demo/race", exchange -> handle(exchange, "POST", this::runRace));
        server.createContext("/api/demo/decline", exchange -> handle(exchange, "POST", this::runDecline));
        server.createContext("/api/demo/full", exchange -> handle(exchange, "POST", this::runFullDemo));
        server.createContext("/api/expire", exchange -> handle(exchange, "POST", this::expireHolds));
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
        if (path.contains("..")) {
            sendJson(exchange, 400, Map.of("error", "Bad path"));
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

    private Object health(HttpExchange exchange) {
        return Map.of(
                "ok", true,
                "product", "SeatWise",
                "events", app.events().listUpcoming().size(),
                "holdAttempts", app.inventory().holdAttempts(),
                "holdConflicts", app.inventory().holdConflicts());
    }

    private Object listEvents(HttpExchange exchange) {
        List<Map<String, Object>> events = new ArrayList<>();
        for (Event event : app.events().listUpcoming()) {
            events.add(eventJson(event));
        }
        return Map.of("events", events);
    }

    private Object listSeats(HttpExchange exchange) {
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
        payload.put("holdAttempts", app.inventory().holdAttempts());
        payload.put("holdConflicts", app.inventory().holdConflicts());
        return payload;
    }

    private Object holdSeats(HttpExchange exchange) throws IOException {
        Map<String, Object> body = readBody(exchange);
        String eventId = JsonSupport.text(body, "eventId");
        List<String> seatIds = JsonSupport.stringList(body, "seatIds");
        Customer customer = customerFrom(body);
        Money quote = app.checkout().quote(eventId, seatIds);
        Booking held = app.checkout().hold(eventId, customer, seatIds);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("booking", bookingJson(held));
        payload.put("quote", quote.toPlainString());
        payload.put("message", "Hold created. Pay within the hold window to confirm.");
        return payload;
    }

    private Object payConfirm(HttpExchange exchange) throws IOException {
        Map<String, Object> body = readBody(exchange);
        String bookingId = JsonSupport.text(body, "bookingId");
        PaymentMethod method = PaymentMethod.valueOf(JsonSupport.text(body, "method").toUpperCase());
        String instrument = JsonSupport.text(body, "instrumentRef");
        Booking confirmed = app.checkout().payAndConfirm(bookingId, method, instrument);
        return Map.of(
                "booking", bookingJson(confirmed),
                "message", "Payment accepted. Booking confirmed.");
    }

    private Object cancelBooking(HttpExchange exchange) throws IOException {
        Map<String, Object> body = readBody(exchange);
        String bookingId = JsonSupport.text(body, "bookingId");
        String reason = JsonSupport.text(body, "reason");
        if (reason.isBlank()) {
            reason = "customer request";
        }
        Booking cancelled = app.bookings().cancel(bookingId, reason);
        return Map.of("booking", bookingJson(cancelled), "message", "Booking cancelled.");
    }

    private Object lookupBookings(HttpExchange exchange) {
        String email = query(exchange, "email");
        if (email.isBlank()) {
            throw new SeatWiseException("WEB", "email query parameter is required");
        }
        List<Map<String, Object>> bookings = new ArrayList<>();
        for (Booking booking : app.bookings().findByCustomerEmail(email)) {
            bookings.add(bookingJson(booking));
        }
        return Map.of("email", email, "bookings", bookings);
    }

    private Object listNotifications(HttpExchange exchange) {
        List<Map<String, Object>> notes = new ArrayList<>();
        for (Notification note : app.notifications().all()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", note.id());
            row.put("bookingId", note.bookingId());
            row.put("channel", note.channel().name());
            row.put("recipient", note.recipient());
            row.put("subject", note.subject());
            row.put("body", note.body());
            row.put("sentAt", note.sentAt().toString());
            row.put("delivered", note.delivered());
            notes.add(row);
        }
        return Map.of("notifications", notes);
    }

    private Object runRace(HttpExchange exchange) throws IOException {
        Map<String, Object> body = readBody(exchange);
        String eventId = JsonSupport.text(body, "eventId");
        if (eventId.isBlank()) {
            eventId = firstEventId();
        }
        String contested = firstAvailableSeat(eventId);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger losses = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(RACE_THREADS);
        ExecutorService pool = Executors.newFixedThreadPool(RACE_THREADS);
        for (int i = 0; i < RACE_THREADS; i++) {
            int racer = i;
            String raceEventId = eventId;
            pool.execute(() -> {
                awaitQuiet(start);
                Customer customer = new Customer("Racer " + racer, "racer" + racer + "@example.com");
                try {
                    app.checkout().hold(raceEventId, customer, List.of(contested));
                    wins.incrementAndGet();
                } catch (SeatUnavailableException ex) {
                    losses.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        awaitQuiet(done);
        pool.shutdownNow();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("seatId", contested);
        payload.put("winners", wins.get());
        payload.put("losers", losses.get());
        payload.put("holdAttempts", app.inventory().holdAttempts());
        payload.put("holdConflicts", app.inventory().holdConflicts());
        payload.put("message", "Race finished. Exactly one winner expected for a correct lock.");
        return payload;
    }

    private Object runDecline(HttpExchange exchange) throws IOException {
        Map<String, Object> body = readBody(exchange);
        String eventId = JsonSupport.text(body, "eventId");
        if (eventId.isBlank()) {
            eventId = firstEventId();
        }
        String seatId = firstAvailableSeat(eventId);
        Customer customer = new Customer("Bilal Ahmed", "bilal@example.com");
        Booking held = app.checkout().hold(eventId, customer, List.of(seatId));
        try {
            app.checkout().payAndConfirm(held.id(), PaymentMethod.CARD, "FAIL-0000");
            throw new IllegalStateException("expected payment failure");
        } catch (PaymentFailedException ex) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("bookingId", held.id());
            payload.put("seatId", seatId);
            payload.put("seatStatus", app.inventory().statusOf(eventId, seatId).name());
            payload.put("error", ex.getMessage());
            payload.put("message", "Payment declined and hold rolled back. Seat is AVAILABLE again.");
            return payload;
        }
    }

    private Object runFullDemo(HttpExchange exchange) throws IOException {
        Path db = Path.of("data", "seatwise-web-demo.db");
        Files.deleteIfExists(db);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream original = System.out;
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            DemoRunner.run(db);
        } finally {
            System.setOut(original);
        }
        String output = buffer.toString(StandardCharsets.UTF_8);
        List<String> highlights = new ArrayList<>();
        for (String key : List.of("CONFIRMED", "PAYMENT FAILED", "EXPIRED", "RACE winners=")) {
            for (String line : output.split("\\R")) {
                if (line.contains(key)) {
                    highlights.add(line.trim());
                    break;
                }
            }
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("highlights", highlights);
        payload.put("log", output);
        payload.put("message", "Full scripted demo complete (happy path, decline, expiry, race).");
        return payload;
    }

    private Object expireHolds(HttpExchange exchange) {
        int expired = app.bookings().expireHolds();
        return Map.of("expired", expired, "message", "Expired " + expired + " hold(s).");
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
        return row;
    }

    private Customer customerFrom(Map<String, Object> body) {
        String name = JsonSupport.text(body, "name");
        String email = JsonSupport.text(body, "email");
        String phone = JsonSupport.text(body, "phone");
        if (phone.isBlank()) {
            return new Customer(name, email);
        }
        return new Customer(name, email, phone);
    }

    private String firstEventId() {
        List<Event> events = app.events().listUpcoming();
        if (events.isEmpty()) {
            throw new SeatWiseException("WEB", "No upcoming events");
        }
        return events.get(0).id();
    }

    private String firstAvailableSeat(String eventId) {
        Map<String, SeatStatus> statuses = app.inventory().snapshot(eventId);
        for (Seat seat : app.events().seatsOf(eventId)) {
            if (statuses.getOrDefault(seat.id(), SeatStatus.AVAILABLE) == SeatStatus.AVAILABLE) {
                return seat.id();
            }
        }
        throw new SeatWiseException("WEB", "No available seats left on this event");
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
            sendJson(exchange, 400, Map.of(
                    "error", ex.getMessage(),
                    "errorCode", ex.errorCode()));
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
        return type != null && type.toLowerCase(java.util.Locale.ROOT).startsWith("application/json");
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
        if (path.endsWith(".svg")) {
            return "image/svg+xml";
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
            // fall through to OS open
        }
        try {
            new ProcessBuilder("open", url).start();
        } catch (IOException ignored) {
            System.out.println("Open this URL manually: " + url);
        }
    }

    private static void awaitQuiet(CountDownLatch latch) {
        try {
            if (!latch.await(RACE_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out waiting for race workers");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }

    @FunctionalInterface
    private interface ApiHandler {
        Object handle(HttpExchange exchange) throws Exception;
    }
}
