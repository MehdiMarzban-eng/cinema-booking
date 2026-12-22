package com.mehdimarzban.cinema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
public class BoxOffice {
    public record Show(long id, int filmId, String title, String genre, int minutes,
                       String auditorium, Instant startsAt, int priceCents) {}
    public record Seat(String seat, boolean available) {}
    public record Ticket(UUID id, long screeningId, List<String> seats, int totalCents,
                         String state, Instant expiresAt) {}

    private static final String FREE = """
        (b.id is null or b.state = 'CANCELLED' or
            (b.state = 'HELD' and b.expires_at <= statement_timestamp()))
        """;
    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate named;

    public BoxOffice(JdbcTemplate db) {
        this.db = db;
        named = new NamedParameterJdbcTemplate(db);
    }

    public List<Show> shows(String search) {
        return db.query("""
            select s.id, f.id, title, genre, minutes, auditorium, starts_at, price_cents
            from screenings s join films f on s.film_id = f.id
            where starts_at > now() and strpos(lower(title), lower(?)) > 0
            order by starts_at, f.id
            """, (rs, i) -> new Show(rs.getLong(1), rs.getInt(2), rs.getString(3),
                rs.getString(4), rs.getInt(5), rs.getString(6), rs.getTimestamp(7).toInstant(),
                rs.getInt(8)), search.strip());
    }

    public List<Seat> seats(long show) {
        var rows = db.query("select i.seat, " + FREE + """
                and s.starts_at > statement_timestamp()
                from inventory i join screenings s on s.id = i.screening_id
                left join bookings b on i.booking_id = b.id
                where i.screening_id = ? order by left(i.seat, 1), length(i.seat), i.seat
                """, (rs, i) -> new Seat(rs.getString(1), rs.getBoolean(2)), show);
        if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Screening not found.");
        return rows;
    }

    @Transactional
    public Ticket hold(long show, List<String> seats) {
        var ordered = seats.stream().distinct().sorted().toList();
        if (ordered.size() != seats.size())
            throw new ResponseStatusException(BAD_REQUEST, "Seat numbers must be unique.");
        var id = UUID.randomUUID();
        var args = java.util.Map.of("show", show, "seats", ordered, "id", id);
        // Lock only requested seats in a consistent order. Read availability in a NEW
        // statement so READ COMMITTED sees the winner after a concurrent lock wait.
        var locked = named.queryForList("""
            select seat from inventory where screening_id = :show and seat in (:seats)
            order by seat for update
            """, args, String.class);
        if (locked.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Screening not found.");
        var free = named.queryForObject("""
            select count(*) from inventory i left join bookings b on i.booking_id = b.id
            where i.screening_id = :show and i.seat in (:seats) and
            """ + FREE, args, Integer.class);
        if (free != ordered.size())
            throw new ResponseStatusException(CONFLICT, "Some seats are unavailable. Choose again.");
        int inserted = db.update("""
            insert into bookings (id, screening_id, seats, total_cents, state, expires_at)
            select ?, id, ?, price_cents * ?, 'HELD', least(starts_at, statement_timestamp() + interval '5 minutes')
            from screenings where id = ? and starts_at > statement_timestamp()
            """, id, String.join(",", ordered), ordered.size(), show);
        if (inserted == 0) throw new ResponseStatusException(CONFLICT, "This screening has started.");
        named.update("""
            update inventory set booking_id = :id where screening_id = :show and seat in (:seats)
            """, args);
        return ticket(id);
    }

    public Ticket ticket(UUID id) {
        return db.query("""
            select screening_id, seats, total_cents,
            case when state = 'HELD' and expires_at <= statement_timestamp() then 'EXPIRED' else state end,
            expires_at from bookings where id = ?
            """, (rs, i) -> new Ticket(id, rs.getLong(1), List.of(rs.getString(2).split(",")),
                rs.getInt(3), rs.getString(4), rs.getTimestamp(5).toInstant()), id)
            .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Booking not found."));
    }

    @Transactional
    public Ticket finish(UUID id, boolean confirm) {
        // Share the inventory lock order with hold(), including across expiry.
        db.queryForList("select seat from inventory where booking_id = ? order by seat for update", id);
        var current = ticket(id);
        String next = confirm ? "CONFIRMED" : "CANCELLED";
        if (current.state().equals(next)) return current;
        int changed = db.update("""
            update bookings set state = ? where id = ? and state = 'HELD'
            and expires_at > statement_timestamp()
            """, next, id);
        if (changed != 1) throw new ResponseStatusException(CONFLICT, "This hold is no longer active.");
        return ticket(id);
    }
}
