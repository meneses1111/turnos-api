package dev.portafolio.turnos;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(BookingIntegrationTest.FixedClock.class)
class BookingIntegrationTest {
    private static final String RESERVATIONS = "/api/v1/reservations";
    private static final String TOMORROW = "2030-06-13";
    private static final String SLOT = "2030-06-13T09:00:00-05:00";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcClient jdbc;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @AfterEach
    void closeHttpClient() {
        http.close();
    }

    @Test
    void acceptsExactlyOneConcurrentRequestForAnInstantRegardlessOfOffset() throws Exception {
        UUID room = createRoom();
        var startTogether = new CyclicBarrier(2);

        HttpResponse<String> first;
        HttpResponse<String> second;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var firstRequest = pool.submit(() -> {
                startTogether.await(5, TimeUnit.SECONDS);
                return reserve(room, SLOT);
            });
            var secondRequest = pool.submit(() -> {
                startTogether.await(5, TimeUnit.SECONDS);
                return reserve(room, "2030-06-13T14:00:00Z");
            });
            first = firstRequest.get(15, TimeUnit.SECONDS);
            second = secondRequest.get(15, TimeUnit.SECONDS);
        }

        assertThat(new int[]{first.statusCode(), second.statusCode()}).containsExactlyInAnyOrder(201, 409);
        var confirmed = first.statusCode() == 201 ? first : second;
        var rejected = first.statusCode() == 409 ? first : second;
        assertThat(JSON.readTree(rejected.body()).path("detail").asString()).contains("ya está reservado");
        JsonNode reservation = JSON.readTree(confirmed.body());
        String location = confirmed.headers().firstValue("location").orElseThrow();
        assertThat(location).isEqualTo(RESERVATIONS + "/" + reservation.path("id").asString());
        assertThat(reservation.path("resourceId").asString()).isEqualTo(room.toString());
        assertThat(JSON.readTree(send(get(location)).body())).isEqualTo(reservation);

        long rows = jdbc.sql("SELECT count(*) FROM reservation WHERE resource_id = :room")
            .param("room", room).query(Long.class).single();
        assertThat(rows).isEqualTo(1);
        JsonNode availability = availability(room, TOMORROW);
        assertThat(availability.path("availableStarts").size()).isEqualTo(19);
    }

    @Test
    void permitsTheSameSlotForDifferentResources() throws Exception {
        assertThat(reserve(createRoom(), SLOT).statusCode()).isEqualTo(201);
        assertThat(reserve(createRoom(), SLOT).statusCode()).isEqualTo(201);
    }

    @Test
    void listsOnlyFutureStartsInTheBusinessTimeZone() throws Exception {
        UUID room = createRoom();
        assertThat(send(get("/api/v1/resources")).body()).contains(room.toString());
        JsonNode availability = availability(room, "2030-06-12");
        JsonNode starts = availability.path("availableStarts");
        assertThat(availability.path("zone").asString()).isEqualTo("America/Bogota");
        assertThat(starts.size()).isEqualTo(11);
        var firstStart = OffsetDateTime.parse(starts.get(0).asString());
        assertThat(firstStart.toInstant()).isEqualTo(Instant.parse("2030-06-12T17:30:00Z"));
        assertThat(firstStart.getOffset()).isEqualTo(ZoneOffset.ofHours(-5));
    }

    @Test
    void rejectsPastMisalignedClosedAndOutOfRangeStarts() throws Exception {
        UUID room = createRoom();
        for (String start : new String[]{
            "2030-06-12T12:00:00-05:00", "2030-06-13T09:15:00-05:00",
            "2030-06-13T09:00:01-05:00", "2030-06-13T18:00:00-05:00",
            "2030-09-11T09:00:00-05:00"
        }) {
            assertThat(reserve(room, start).statusCode()).as(start).isEqualTo(400);
        }
        assertThat(send(get(availabilityPath(room, "not-a-date"))).statusCode()).isEqualTo(400);
    }

    @Test
    void returnsClientErrorsForMissingAndMalformedRequests() throws Exception {
        UUID missing = UUID.randomUUID();
        assertThat(reserve(missing, SLOT).statusCode()).isEqualTo(404);
        assertThat(send(get(availabilityPath(missing, TOMORROW))).statusCode()).isEqualTo(404);
        assertThat(send(get(RESERVATIONS + "/" + missing)).statusCode()).isEqualTo(404);
        assertThat(send(post("{}")).statusCode()).isEqualTo(400);
    }

    private UUID createRoom() {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO bookable_resource (id, name) VALUES (:id, :name)")
            .param("id", id).param("name", "Sala de integración").update();
        return id;
    }

    private JsonNode availability(UUID room, String date) throws Exception {
        var response = send(get(availabilityPath(room, date)));
        assertThat(response.statusCode()).isEqualTo(200);
        return JSON.readTree(response.body());
    }

    private String availabilityPath(UUID room, String date) {
        return "/api/v1/resources/" + room + "/availability?date=" + date;
    }

    private HttpResponse<String> reserve(UUID room, String start) throws Exception {
        return send(post("""
            {"resourceId":"%s", "startsAt":"%s"}
            """.formatted(room, start)));
    }

    private HttpRequest post(String body) {
        return request(RESERVATIONS).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private HttpRequest get(String path) {
        return request(path).GET().build();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(10));
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(Instant.parse("2030-06-12T17:15:00Z"), ZoneOffset.UTC);
        }
    }
}
