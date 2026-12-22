package com.mehdimarzban.cinema;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingTests {
    static EmbeddedPostgres postgres;
    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) throws IOException {
        postgres = EmbeddedPostgres.start();
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "");
    }

    @AfterAll
    static void close() throws IOException {
        if (postgres != null) postgres.close();
    }

    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate db;
    long show;

    @BeforeEach
    void futureShow() {
        show = db.queryForObject("select max(id) from screenings where starts_at > now() + interval '1 hour'", Long.class);
    }

    ResponseEntity<JsonNode> hold(long id, String... seats) {
        return http.postForEntity("/api/bookings", new BookingApi.HoldRequest(id, List.of(seats)), JsonNode.class);
    }

    int confirm(String id) {
        return http.postForEntity("/api/bookings/" + id + "/confirm", null, String.class).getStatusCode().value();
    }

    boolean free(String seat) {
        var rows = http.getForObject("/api/screenings/" + show + "/seats", BoxOffice.Seat[].class);
        assertEquals(60, rows.length);
        return java.util.Arrays.stream(rows).filter(s -> seat.equals(s.seat())).findFirst().orElseThrow().available();
    }

    @Test void programmeAndPricing() {
        var shows = http.getForObject("/api/screenings?search=ORBIT", BoxOffice.Show[].class);
        assertTrue(shows.length >= 18);
        for (var s : shows) assertEquals("After Orbit", s.title());
        var screening = shows[shows.length - 1];
        var response = hold(screening.id(), "A1", "A2");
        assertEquals(201, response.getStatusCode().value());
        assertEquals(screening.priceCents() * 2, response.getBody().get("totalCents").asInt());
        assertEquals("HELD", response.getBody().get("state").asText());
    }

    @Test void invalidRequests() {
        for (var seats : List.of(new String[]{}, new String[]{"A1","A1"}, new String[]{"A11"},
                new String[]{"F1","F2","F3","F4","F5","F6","F7","F8","F9"}))
            assertEquals(400, hold(show, seats).getStatusCode().value());
        assertEquals(404, hold(999999, "A1").getStatusCode().value());
        assertEquals(404, confirm(UUID.randomUUID().toString()));
    }

    @Test void atomicGroupAndRelease() {
        var id = hold(show, "B2").getBody().get("id").asText();
        assertEquals(409, hold(show, "B1", "B2").getStatusCode().value());
        assertTrue(free("B1"));
        assertFalse(free("B2"));
        http.delete("/api/bookings/" + id);
        assertTrue(free("B2"));
        assertEquals(409, confirm(id));
        assertEquals(201, hold(show, "B1","B2").getStatusCode().value());
    }

    @Test void expiredOwnerCannotConfirmReassignedSeat() {
        var old = hold(show, "C1").getBody().get("id").asText();
        db.update("update bookings set expires_at = now() - interval '1 second' where id = ?", UUID.fromString(old));
        assertTrue(free("C1"));
        assertEquals("EXPIRED", http.getForObject("/api/bookings/" + old, BoxOffice.Ticket.class).state());
        var next = hold(show, "C1").getBody().get("id").asText();
        assertEquals(409, confirm(old));
        assertEquals(200, confirm(next));
        assertEquals(200, confirm(next));
        assertEquals(409, http.exchange("/api/bookings/" + next, HttpMethod.DELETE, null, String.class).getStatusCode().value());
        assertFalse(free("C1"));
    }

    @Test void differentShowsHaveIndependentInventory() {
        long other = db.queryForObject("select min(id) from screenings where starts_at > now() + interval '1 hour'", Long.class);
        assertNotEquals(other, show);
        assertEquals(201, hold(show, "F10").getStatusCode().value());
        assertEquals(201, hold(other, "F10").getStatusCode().value());
    }

    @Test void closedScreeningRejectsHolds() {
        long past = db.queryForObject("""
            insert into screenings (film_id, auditorium, starts_at, price_cents)
            values (1, 'Closed', now() - interval '1 hour', 1100) returning id
            """, Long.class);
        db.update("insert into inventory (screening_id, seat) values (?, 'A1')", past);
        assertEquals(409, hold(past, "A1").getStatusCode().value());
    }

    @Test @Timeout(30)
    void onlyOneWinner() throws Exception {
        int count = 8;
        var barrier = new CyclicBarrier(count);
        try (var pool = Executors.newFixedThreadPool(count)) {
            var attempts = new java.util.ArrayList<Future<Integer>>();
            for (int i = 0; i < count; i++) {
                String[] seats = i % 2 == 0 ? new String[]{"D1","D2"} : new String[]{"D2","D1"};
                attempts.add(pool.submit(() -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    return hold(show, seats).getStatusCode().value();
                }));
            }
            int winners = 0;
            for (var attempt : attempts) {
                if (attempt.get() == 201) winners++;
                else assertEquals(409, attempt.get());
            }
            assertEquals(1, winners);
            assertFalse(free("D1"));
            assertFalse(free("D2"));
        }
    }
}
