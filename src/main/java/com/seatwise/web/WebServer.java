package com.seatwise.web;

import com.seatwise.app.SeatWiseApp;
import com.seatwise.booking.Booking;
import com.seatwise.booking.Customer;
import com.seatwise.catalog.Event;
import com.seatwise.catalog.Seat;
import com.seatwise.catalog.SeatStatus;
import com.seatwise.catalog.Section;
import com.seatwise.common.EntityNotFoundException;
import com.seatwise.common.Guard;
import com.seatwise.common.InvalidStateTransitionException;
import com.seatwise.common.PaymentFailedException;
import com.seatwise.common.SeatUnavailableException;
import com.seatwise.common.SeatWiseException;
import com.seatwise.notification.Notification;
import com.seatwise.payment.PaymentMethod;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local web front end for SeatWise. A small JSON API over the existing services plus one static page.
 * It listens on the loopback address only, so it is reachable from this computer and nothing else.
 */
public final class WebServer implements AutoCloseable {

    static final String PAGE_RESOURCE = "/web/index.html";
    private static final String JSON_TYPE = "application/json; charset=utf-8";
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final int WORKER_THREADS = 4;
    private static final int OK = 200;
    private static final int BAD_REQUEST = 400;
    private static final int PAYMENT_REQUIRED = 402;
    private static final int NOT_FOUND = 404;
    private static final int METHOD_NOT_ALLOWED = 405;
    private static final int CONFLICT = 409;
    private static final int TOO_LARGE = 413;
    private static final int UNSUPPORTED_TYPE = 415;

    private final SeatWiseApp app;
    private final HttpServer server;
    private final ExecutorService workers;
    private final List<Route> routes = new ArrayList<>();

    private WebServer(SeatWiseApp app, HttpServer server) {
        this.app = app;
        this.server = server;
        this.workers = Executors.newFixedThreadPool(WORKER_THREADS, runnable -> {
            Thread thread = new Thread(runnable, "seatwise-web");
            thread.setDaemon(true);
            return thread;
        });
        registerRoutes();
        server.createContext("/", this::dispatch);
        server.setExecutor(workers);
    }

    /** Starts the server on the loopback address. Port 0 picks a free port. */
    public static WebServer start(SeatWiseApp app, int port) throws IOException {
        Guard.notNull(app, "app");
        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        WebServer web = new WebServer(app, http);
        http.start();
        return web;
    }

    public int port() {
        return server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
        workers.shutdownNow();
    }

    private void registerRoutes() {
        routes.add(new Route("GET", "/api/events", this::listEvents));
        routes.add(new Route("GET", "/api/events/([^/]+)/seats", this::seatMap));
        routes.add(new Route("POST", "/api/holds", this::hold));
        routes.add(new Route("POST", "/api/bookings/([^/]+)/pay", this::pay));
        routes.add(new Route("POST", "/api/bookings/([^/]+)/cancel", this::cancel));
        routes.add(new Route("GET", "/api/bookings", this::bookingsByEmail));
        routes.add(new Route("GET", "/api/notifications", this::notifications));
    }

    private void dispatch(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("GET".equals(method) && ("/".equals(path) || "/index.html".equals(path))) {
                sendPage(exchange);
                return;
            }
            send(exchange, route(exchange, method, path));
        }
    }

    private Reply route(HttpExchange exchange, String method, String path) throws IOException {
        boolean pathKnown = false;
        for (Route route : routes) {
            Matcher matcher = route.pattern().matcher(path);
            if (!matcher.matches()) {
                continue;
            }
            pathKnown = true;
            if (route.method().equals(method)) {
                return invoke(exchange, route, matcher);
            }
        }
        return pathKnown ? error(METHOD_NOT_ALLOWED, "method_not_allowed", "Method not allowed for " + path)
                : error(NOT_FOUND, "not_found", "No such page: " + path);
    }

    private Reply invoke(HttpExchange exchange, Route route, Matcher matcher) throws IOException {
        Reply rejected = "POST".equals(route.method()) ? checkJsonRequest(exchange) : null;
        if (rejected != null) {
            return rejected;
        }
        try {
            Map<String, Object> body = Map.of();
            if ("POST".equals(route.method())) {
                Optional<Map<String, Object>> read = readBody(exchange);
                if (read.isEmpty()) {
                    return error(TOO_LARGE, "too_large", "Request body is too large");
                }
                body = read.get();
            }
            List<String> params = new ArrayList<>();
            for (int i = 1; i <= matcher.groupCount(); i++) {
                params.add(URLDecoder.decode(matcher.group(i), StandardCharsets.UTF_8));
            }
            Request request = new Request(params, parseQuery(exchange.getRequestURI().getRawQuery()), body);
            return route.handler().handle(request);
        } catch (SeatWiseException e) {
            return error(statusOf(e), e.errorCode(), e.getMessage());
        } catch (IllegalArgumentException e) {
            return error(BAD_REQUEST, "bad_request", e.getMessage());
        }
    }

    /** Browsers cannot send a cross-site JSON content type without a CORS preflight, which we never allow. */
    private static Reply checkJsonRequest(HttpExchange exchange) {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.toLowerCase().startsWith("application/json")) {
            return error(UNSUPPORTED_TYPE, "unsupported_media_type", "Content-Type must be application/json");
        }
        return null;
    }

    private static Optional<Map<String, Object>> readBody(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            byte[] bytes = in.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                return Optional.empty();
            }
            Object parsed = Json.parse(new String(bytes, StandardCharsets.UTF_8));
            if (parsed instanceof Map<?, ?> map) {
                Map<String, Object> result = new LinkedHashMap<>();
                map.forEach((key, value) -> result.put(String.valueOf(key), value));
                return Optional.of(result);
            }
            throw new IllegalArgumentException("The request body must be a JSON object");
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> query = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return query;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            query.put(URLDecoder.decode(key, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return query;
    }

    private static int statusOf(SeatWiseException e) {
        if (e instanceof EntityNotFoundException) {
            return NOT_FOUND;
        }
        if (e instanceof SeatUnavailableException || e instanceof InvalidStateTransitionException) {
            return CONFLICT;
        }
        if (e instanceof PaymentFailedException) {
            return PAYMENT_REQUIRED;
        }
        return BAD_REQUEST;
    }

    private static Reply error(int status, String code, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", code);
        body.put("message", message);
        return new Reply(status, body);
    }

    private void sendPage(HttpExchange exchange) throws IOException {
        InputStream in = WebServer.class.getResourceAsStream(PAGE_RESOURCE);
        if (in == null) {
            send(exchange, error(NOT_FOUND, "not_found", "The page is missing from the jar"));
            return;
        }
        byte[] page;
        try (in) {
            page = in.readAllBytes();
        }
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(OK, page.length);
        exchange.getResponseBody().write(page);
    }

    private static void send(HttpExchange exchange, Reply reply) throws IOException {
        byte[] bytes = Json.write(reply.body()).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", JSON_TYPE);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(reply.status(), bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    // ---- handlers ----

    private Reply listEvents(Request request) {
        List<Object> out = new ArrayList<>();
        for (Event event : app.events().listUpcoming()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", event.id());
            item.put("title", event.title());
            item.put("description", event.description());
            item.put("category", event.category());
            item.put("venue", event.venue().name());
            item.put("city", event.venue().city());
            item.put("startsAt", event.startsAt().toString());
            item.put("capacity", event.capacity());
            item.put("sections", sectionsOf(event));
            out.add(item);
        }
        return new Reply(OK, out);
    }

    private static List<Object> sectionsOf(Event event) {
        List<Object> sections = new ArrayList<>();
        for (Section section : event.sections()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", section.name());
            item.put("tier", section.tier().name());
            item.put("price", section.basePrice().toPlainString());
            sections.add(item);
        }
        return sections;
    }

    private Reply seatMap(Request request) {
        Event event = app.events().getById(request.param(0));
        Map<String, SeatStatus> statuses = app.inventory().snapshot(event.id());
        List<Object> seats = new ArrayList<>();
        for (Seat seat : app.events().seatsOf(event.id())) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", labelOf(seat.id()));
            item.put("section", seat.section());
            item.put("row", seat.row());
            item.put("number", seat.number());
            item.put("status", String.valueOf(statuses.get(seat.id())));
            item.put("price", event.basePriceOf(seat.section()).toPlainString());
            seats.add(item);
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        app.inventory().counts(event.id()).forEach((status, count) -> counts.put(status.name(), count));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventId", event.id());
        body.put("seats", seats);
        body.put("counts", counts);
        return new Reply(OK, body);
    }

    private Reply hold(Request request) {
        String eventId = request.text("eventId");
        Customer customer = new Customer(request.text("name"), request.text("email"), request.optionalText("phone"));
        List<String> seatIds = new ArrayList<>();
        for (String label : request.textList("seats")) {
            seatIds.add(label.contains(":") ? label : eventId + ":" + label);
        }
        return new Reply(OK, bookingJson(app.checkout().hold(eventId, customer, seatIds)));
    }

    private Reply pay(Request request) {
        PaymentMethod method = PaymentMethod.valueOf(request.text("method").toUpperCase());
        Booking booking = app.checkout().payAndConfirm(request.param(0), method, request.text("reference"));
        return new Reply(OK, bookingJson(booking));
    }

    private Reply cancel(Request request) {
        return new Reply(OK, bookingJson(app.bookings().cancel(request.param(0), "customer request")));
    }

    private Reply bookingsByEmail(Request request) {
        List<Object> out = new ArrayList<>();
        for (Booking booking : app.bookings().findByCustomerEmail(request.query("email"))) {
            out.add(bookingJson(booking));
        }
        return new Reply(OK, out);
    }

    private Reply notifications(Request request) {
        List<Object> out = new ArrayList<>();
        for (Notification note : app.notifications().all()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("bookingId", note.bookingId());
            item.put("channel", note.channel().name());
            item.put("recipient", note.recipient());
            item.put("subject", note.subject());
            item.put("body", note.body());
            item.put("sentAt", note.sentAt().toString());
            out.add(item);
        }
        return new Reply(OK, out);
    }

    private static Map<String, Object> bookingJson(Booking booking) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", booking.id());
        item.put("eventId", booking.eventId());
        item.put("status", booking.status().name());
        item.put("seats", booking.seatIds().stream().map(WebServer::labelOf).toList());
        item.put("total", booking.totalAmount().toPlainString());
        item.put("name", booking.customer().name());
        item.put("email", booking.customer().email());
        item.put("expiresAt", booking.expiresAt().map(Object::toString).orElse(null));
        item.put("paymentId", booking.paymentId().orElse(null));
        return item;
    }

    private static String labelOf(String seatId) {
        int colon = seatId.indexOf(':');
        return colon < 0 ? seatId : seatId.substring(colon + 1);
    }

    // ---- small value types ----

    private interface Handler {
        Reply handle(Request request);
    }

    private record Route(String method, Pattern pattern, Handler handler) {

        Route(String method, String regex, Handler handler) {
            this(method, Pattern.compile(regex), handler);
        }
    }

    private record Reply(int status, Object body) {
    }

    private record Request(List<String> params, Map<String, String> query, Map<String, Object> body) {

        String param(int index) {
            return params.get(index);
        }

        String query(String name) {
            String value = query.get(name);
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException("Missing query parameter: " + name);
            }
            return value;
        }

        String text(String name) {
            Object value = body.get(name);
            if (!(value instanceof String string) || string.isBlank()) {
                throw new IllegalArgumentException("Missing or empty field: " + name);
            }
            return string.trim();
        }

        String optionalText(String name) {
            Object value = body.get(name);
            return value instanceof String string && !string.isBlank() ? string.trim() : null;
        }

        List<String> textList(String name) {
            Object value = body.get(name);
            if (!(value instanceof List<?> items) || items.isEmpty()) {
                throw new IllegalArgumentException("Missing or empty list: " + name);
            }
            List<String> result = new ArrayList<>();
            for (Object item : items) {
                if (!(item instanceof String string) || string.isBlank()) {
                    throw new IllegalArgumentException("Every entry in " + name + " must be text");
                }
                result.add(string.trim());
            }
            return result;
        }
    }
}
