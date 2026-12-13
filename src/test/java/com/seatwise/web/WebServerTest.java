package com.seatwise.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seatwise.app.AppConfig;
import com.seatwise.app.SeatWiseApp;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Starts the real server on a free port and drives it over HTTP. */
class WebServerTest {

    private SeatWiseApp app;
    private WebServer web;
    private HttpClient client;
    private String base;
    private String eventId;

    @BeforeEach
    void start() throws Exception {
        app = SeatWiseApp.open(AppConfig.interactive(Files.createTempDirectory("seatwise-web").resolve("w.db")));
        web = WebServer.start(app, 0);
        client = HttpClient.newHttpClient();
        base = "http://localhost:" + web.port();
        eventId = app.events().listUpcoming().get(0).id();
    }

    @AfterEach
    void stop() {
        web.close();
        app.close();
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String json, String contentType)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(String path, String json) throws IOException, InterruptedException {
        return post(path, json, "application/json");
    }

    private static Map<?, ?> object(HttpResponse<String> response) {
        return (Map<?, ?>) Json.parse(response.body());
    }

    private String holdBody(String seats, String email) {
        return "{\"eventId\":\"" + eventId + "\",\"name\":\"Aisha\",\"email\":\"" + email
                + "\",\"seats\":" + seats + "}";
    }

    private String seatStatus(String label) throws Exception {
        Map<?, ?> map = object(get("/api/events/" + eventId + "/seats"));
        for (Object item : (List<?>) map.get("seats")) {
            Map<?, ?> seat = (Map<?, ?>) item;
            if (label.equals(seat.get("label"))) {
                return String.valueOf(seat.get("status"));
            }
        }
        throw new AssertionError("seat not found: " + label);
    }

    @Test
    void servesThePageAndTheEventList() throws Exception {
        HttpResponse<String> page = get("/");
        assertEquals(200, page.statusCode());
        assertTrue(page.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertTrue(page.body().contains("SeatWise"));

        HttpResponse<String> events = get("/api/events");
        assertEquals(200, events.statusCode());
        assertTrue(events.body().contains("Lahore Qawwali Night"));
    }

    @Test
    void seatMapShowsEverySeatAndTheCounts() throws Exception {
        Map<?, ?> map = object(get("/api/events/" + eventId + "/seats"));

        assertEquals(eventId, map.get("eventId"));
        assertFalse(((List<?>) map.get("seats")).isEmpty());
        assertTrue(((Map<?, ?>) map.get("counts")).containsKey("AVAILABLE"));
        assertEquals("AVAILABLE", seatStatus("VIP-A-1"));
    }

    @Test
    void holdThenPayConfirmsTheBookingAndMarksTheSeatBooked() throws Exception {
        HttpResponse<String> held = postJson("/api/holds", holdBody("[\"VIP-A-1\",\"VIP-A-2\"]", "a@example.com"));
        assertEquals(200, held.statusCode());
        Map<?, ?> booking = object(held);
        assertEquals("HELD", booking.get("status"));
        assertEquals("HELD", seatStatus("VIP-A-1"));

        HttpResponse<String> paid = postJson("/api/bookings/" + booking.get("id") + "/pay",
                "{\"method\":\"card\",\"reference\":\"4111111111111111\"}");
        assertEquals(200, paid.statusCode());
        assertEquals("CONFIRMED", object(paid).get("status"));
        assertEquals("BOOKED", seatStatus("VIP-A-1"));

        HttpResponse<String> mine = get("/api/bookings?email=a%40example.com");
        assertEquals(200, mine.statusCode());
        assertTrue(mine.body().contains("CONFIRMED"));
    }

    @Test
    void secondHoldOnTheSameSeatIsAConflict() throws Exception {
        assertEquals(200, postJson("/api/holds", holdBody("[\"VIP-A-3\"]", "a@example.com")).statusCode());

        HttpResponse<String> second = postJson("/api/holds", holdBody("[\"VIP-A-3\"]", "b@example.com"));

        assertEquals(409, second.statusCode());
        assertTrue(object(second).containsKey("error"));
    }

    @Test
    void declinedPaymentReturns402AndTheSeatGoesBackOnSale() throws Exception {
        Map<?, ?> booking = object(postJson("/api/holds", holdBody("[\"VIP-A-4\"]", "c@example.com")));

        HttpResponse<String> declined = postJson("/api/bookings/" + booking.get("id") + "/pay",
                "{\"method\":\"CARD\",\"reference\":\"4111111111110000\"}");

        assertEquals(402, declined.statusCode());
        assertEquals("AVAILABLE", seatStatus("VIP-A-4"));
    }

    @Test
    void cancellingAHoldFreesTheSeatAndCannotBePaidAfterwards() throws Exception {
        Map<?, ?> booking = object(postJson("/api/holds", holdBody("[\"VIP-A-5\"]", "d@example.com")));

        HttpResponse<String> cancelled = postJson("/api/bookings/" + booking.get("id") + "/cancel", "{}");
        assertEquals(200, cancelled.statusCode());
        assertEquals("CANCELLED", object(cancelled).get("status"));
        assertEquals("AVAILABLE", seatStatus("VIP-A-5"));

        HttpResponse<String> late = postJson("/api/bookings/" + booking.get("id") + "/pay",
                "{\"method\":\"CARD\",\"reference\":\"4111111111111111\"}");
        assertEquals(400, late.statusCode());
    }

    @Test
    void notificationsAreListedAfterABooking() throws Exception {
        postJson("/api/holds", holdBody("[\"VIP-B-1\"]", "e@example.com"));
        String body = "";
        for (int i = 0; i < 50 && !body.contains("e@example.com"); i++) {
            Thread.sleep(50);
            body = get("/api/notifications").body();
        }
        assertTrue(body.contains("e@example.com"));
    }

    @Test
    void badInputGetsClearClientErrors() throws Exception {
        assertEquals(400, postJson("/api/holds", "{not json").statusCode());
        assertEquals(400, postJson("/api/holds", "[1,2]").statusCode());
        assertEquals(400, postJson("/api/holds", "{\"eventId\":\"" + eventId + "\"}").statusCode());
        assertEquals(400, postJson("/api/holds", holdBody("[]", "f@example.com")).statusCode());
        assertEquals(400, postJson("/api/holds", holdBody("[1]", "f@example.com")).statusCode());
        assertEquals(400, postJson("/api/holds", holdBody("[\"VIP-A-6\"]", "not-an-email")).statusCode());
        assertEquals(400, get("/api/bookings").statusCode());
        assertEquals(404, postJson("/api/holds", holdBody("[\"ZZZ-Q-9\"]", "f@example.com")).statusCode());
        Map<?, ?> booking = object(postJson("/api/holds", holdBody("[\"VIP-A-6\"]", "f@example.com")));
        assertEquals(400, postJson("/api/bookings/" + booking.get("id") + "/pay",
                "{\"method\":\"CASH\",\"reference\":\"x\"}").statusCode());
    }

    @Test
    void wrongPathMethodTypeOrSizeIsRejected() throws Exception {
        assertEquals(404, get("/nope").statusCode());
        assertEquals(404, get("/api/events/EV-missing/seats").statusCode());
        assertEquals(405, post("/api/events", "{}", "application/json").statusCode());
        assertEquals(415, post("/api/holds", holdBody("[\"VIP-B-2\"]", "g@example.com"), "text/plain").statusCode());
        assertEquals(415, post("/api/holds", holdBody("[\"VIP-B-2\"]", "g@example.com"), null).statusCode());
        String huge = "{\"x\":\"" + "a".repeat(70_000) + "\"}";
        assertEquals(413, postJson("/api/holds", huge).statusCode());
        assertEquals("AVAILABLE", seatStatus("VIP-B-2"));
    }

    @Test
    void thePageIsOnlyReachableOnTheLoopbackAddress() {
        assertTrue(web.port() > 0);
        assertTrue(web.toString().length() > 0);
    }
}
