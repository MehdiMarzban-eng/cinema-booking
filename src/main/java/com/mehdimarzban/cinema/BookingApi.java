package com.mehdimarzban.cinema;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class BookingApi {
    public record HoldRequest(@Positive long screeningId,
        @NotNull @Size(min=1, max=8) List<@NotNull @Pattern(regexp="[A-F]([1-9]|10)") String> seats) {}

    private final BoxOffice office;

    public BookingApi(BoxOffice office) {
        this.office = office;
    }

    @GetMapping("/screenings")
    List<BoxOffice.Show> screenings(@RequestParam(defaultValue="") String search) {
        return office.shows(search);
    }

    @GetMapping("/screenings/{id}/seats")
    List<BoxOffice.Seat> seats(@PathVariable long id) {
        return office.seats(id);
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    BoxOffice.Ticket hold(@Valid @RequestBody HoldRequest request) {
        return office.hold(request.screeningId(), request.seats());
    }

    @GetMapping("/bookings/{id}")
    BoxOffice.Ticket get(@PathVariable UUID id) {
        return office.ticket(id);
    }

    @PostMapping("/bookings/{id}/confirm")
    BoxOffice.Ticket confirm(@PathVariable UUID id) {
        return office.finish(id, true);
    }

    @DeleteMapping("/bookings/{id}")
    BoxOffice.Ticket release(@PathVariable UUID id) {
        return office.finish(id, false);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail error(ResponseStatusException ex) {
        return ProblemDetail.forStatusAndDetail(ex.getStatusCode(), ex.getReason());
    }
}
