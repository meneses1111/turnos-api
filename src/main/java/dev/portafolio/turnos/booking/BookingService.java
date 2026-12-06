package dev.portafolio.turnos.booking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class BookingService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");
    private static final LocalTime OPENS_AT = LocalTime.of(8, 0);
    private static final LocalTime CLOSES_AT = LocalTime.of(18, 0);
    private static final int SLOT_MINUTES = 30;
    private static final int SLOTS_PER_DAY = (int) ChronoUnit.MINUTES.between(OPENS_AT, CLOSES_AT) / SLOT_MINUTES;
    private static final int BOOKING_DAYS = 90;

    private final BookingRepository repository;
    private final Clock clock;

    BookingService(BookingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    List<BookingRepository.BookableResource> resources() {
        return repository.resources();
    }

    Availability availability(UUID resourceId, LocalDate date) {
        requireResource(resourceId);
        Instant now = clock.instant();
        validateDate(date, now);

        OffsetDateTime opens = date.atTime(OPENS_AT).atZone(BUSINESS_ZONE).toOffsetDateTime();
        OffsetDateTime closes = date.atTime(CLOSES_AT).atZone(BUSINESS_ZONE).toOffsetDateTime();
        Set<Instant> occupied = new HashSet<>();
        repository.occupiedStarts(resourceId, opens, closes)
            .forEach(start -> occupied.add(start.toInstant()));

        List<OffsetDateTime> available = IntStream.range(0, SLOTS_PER_DAY)
            .mapToObj(slot -> opens.plusMinutes((long) slot * SLOT_MINUTES))
            .filter(start -> start.toInstant().isAfter(now) && !occupied.contains(start.toInstant()))
            .toList();

        return new Availability(resourceId, date, BUSINESS_ZONE.getId(), available);
    }

    Reservation reserve(UUID resourceId, OffsetDateTime start) {
        var localStart = start.atZoneSameInstant(BUSINESS_ZONE);
        LocalTime time = localStart.toLocalTime();
        Instant now = clock.instant();
        validateDate(localStart.toLocalDate(), now);
        if (!start.toInstant().isAfter(now) || time.isBefore(OPENS_AT) || !time.isBefore(CLOSES_AT)
            || time.getMinute() % SLOT_MINUTES != 0 || time.getSecond() != 0 || time.getNano() != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Elige un turno futuro de 30 minutos entre las 08:00 y las 18:00 de Colombia.");
        }

        requireResource(resourceId);
        return repository.insert(resourceId, start.withOffsetSameInstant(ZoneOffset.UTC))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Ese turno ya está reservado."));
    }

    Reservation get(UUID id) {
        return repository.reservation(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "La reserva no existe."));
    }

    private void requireResource(UUID id) {
        if (!repository.resourceExists(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El recurso no existe.");
        }
    }

    private void validateDate(LocalDate date, Instant now) {
        LocalDate today = now.atZone(BUSINESS_ZONE).toLocalDate();
        if (date.isBefore(today) || date.isAfter(today.plusDays(BOOKING_DAYS))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elige una fecha entre hoy y 90 días a partir de hoy.");
        }
    }

    record Availability(UUID resourceId, LocalDate date, String zone, List<OffsetDateTime> availableStarts) {}
}
