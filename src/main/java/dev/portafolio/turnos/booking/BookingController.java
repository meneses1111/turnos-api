package dev.portafolio.turnos.booking;

import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class BookingController {
    private final BookingService service;
    private final boolean reservationsEnabled;

    BookingController(BookingService service, @Value("${turnos.reservations.enabled:true}") boolean reservationsEnabled) {
        this.service = service;
        this.reservationsEnabled = reservationsEnabled;
    }

    @GetMapping("/resources")
    List<BookingRepository.BookableResource> resources() {
        return service.resources();
    }

    @GetMapping("/resources/{resourceId}/availability")
    BookingService.Availability availability(
        @PathVariable UUID resourceId,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return service.availability(resourceId, date);
    }

    @PostMapping("/reservations")
    ResponseEntity<Reservation> reserve(@Valid @RequestBody CreateReservation body) {
        if (!reservationsEnabled) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El entorno público es de consulta.");
        }
        Reservation reservation = service.reserve(body.resourceId(), body.startsAt());
        URI location = URI.create("/api/v1/reservations/" + reservation.id());
        return ResponseEntity.created(location).body(reservation);
    }

    @GetMapping("/reservations/{id}")
    Reservation get(@PathVariable UUID id) {
        return service.get(id);
    }

    record CreateReservation(@NotNull UUID resourceId, @NotNull OffsetDateTime startsAt) {}
}
