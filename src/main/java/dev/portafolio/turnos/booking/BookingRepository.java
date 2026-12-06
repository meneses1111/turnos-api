package dev.portafolio.turnos.booking;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class BookingRepository {
    private final JdbcClient jdbc;

    BookingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<BookableResource> resources() {
        return jdbc.sql("SELECT id, name FROM bookable_resource ORDER BY name, id")
            .query(BookableResource.class)
            .list();
    }

    boolean resourceExists(UUID id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM bookable_resource WHERE id = :id)")
            .param("id", id)
            .query(Boolean.class)
            .single();
    }

    Set<OffsetDateTime> occupiedStarts(UUID resourceId, OffsetDateTime start, OffsetDateTime end) {
        return jdbc.sql("""
                SELECT starts_at FROM reservation
                WHERE resource_id = :resourceId AND starts_at >= :start AND starts_at < :end
                """)
            .param("resourceId", resourceId)
            .param("start", start)
            .param("end", end)
            .query(OffsetDateTime.class)
            .set();
    }

    Optional<Reservation> insert(UUID resourceId, OffsetDateTime start) {
        return jdbc.sql("""
                INSERT INTO reservation (id, resource_id, starts_at)
                VALUES (:id, :resourceId, :start)
                ON CONFLICT ON CONSTRAINT reservation_slot_unique DO NOTHING
                RETURNING id, resource_id, starts_at
                """)
            .param("id", UUID.randomUUID())
            .param("resourceId", resourceId)
            .param("start", start)
            .query(Reservation.class)
            .optional();
    }

    Optional<Reservation> reservation(UUID id) {
        return jdbc.sql("SELECT id, resource_id, starts_at FROM reservation WHERE id = :id")
            .param("id", id)
            .query(Reservation.class)
            .optional();
    }

    record BookableResource(UUID id, String name) {}
}
