package dev.portafolio.turnos.booking;

import java.time.OffsetDateTime;
import java.util.UUID;

record Reservation(UUID id, UUID resourceId, OffsetDateTime startsAt) {}
