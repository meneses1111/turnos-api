# Turnos API

API REST para reservar salas compartidas en bloques de 30 minutos. Cuando dos usuarios intentan reservar la misma sala y hora, PostgreSQL conserva una sola reserva. La API responde `201 Created` a la solicitud aceptada y `409 Conflict` a la otra.

**Java 21+ · Spring Boot · PostgreSQL · Flyway**

[Contrato OpenAPI](src/main/resources/static/openapi.yaml) · [Migración de base de datos](src/main/resources/db/migration/V1__resources_and_reservations.sql) · [Pruebas de integración](src/test/java/dev/portafolio/turnos/BookingIntegrationTest.java)

## Demo con PostgreSQL

Desde la raíz del proyecto, inicia la pila con Docker Compose. Usa una contraseña exclusiva para esta base de demostración.

```powershell
$env:TURNOS_DB_PASSWORD = Read-Host 'Contraseña de la base de demostración' -MaskInput
docker compose up --build -d
```

Abre [Swagger UI](http://127.0.0.1:8088/swagger-ui/index.html) para explorar y ejecutar las rutas. Con Node.js ejecuta `node scripts/demo-race.mjs` para enviar dos solicitudes para el mismo turno, consultar la única reserva aceptada y comprobar que ya no aparece como libre.

Detén la API y la base con `docker compose down`. La base de demostración queda guardada en el volumen de Compose.

## Flujo y reglas

1. `GET /api/v1/resources` lista las salas. La migración carga Sala Norte y Sala Sur como datos de ejemplo.
2. `GET /api/v1/resources/{id}/availability?date=AAAA-MM-DD` devuelve turnos futuros y libres para el día elegido.
3. `POST /api/v1/reservations` recibe `resourceId` y `startsAt` con desfase horario. La respuesta incluye el identificador de la reserva y su URL en la cabecera `Location`.
4. `GET /api/v1/reservations/{id}` devuelve la reserva confirmada. El horario de una reserva se devuelve en UTC y la disponibilidad se presenta en hora de Colombia.

La jornada va de 08:00 a 18:00 en `America/Bogota` todos los días. El último turno empieza a las 17:30 y se aceptan fechas hasta 90 días a partir de hoy. El catálogo de ejemplo se administra mediante la migración inicial. Esta versión local cubre consulta y confirmación anónima, con datos ficticios.

## Ejecutar en local

Instala Java 21 o posterior y PostgreSQL 18. Crea un rol con contraseña y dos bases de datos vacías. Si las herramientas de PostgreSQL están en `PATH`, puedes ejecutar estos comandos con tu cuenta administradora de PostgreSQL.

```powershell
createuser -U postgres --pwprompt turnos
createdb -U postgres -O turnos turnos
createdb -U postgres -O turnos turnos_test
```

Desde la raíz del repositorio, inicia la API en PowerShell 7.

```powershell
$env:TURNOS_DB_URL = 'jdbc:postgresql://127.0.0.1:5432/turnos'
$env:TURNOS_DB_USER = 'turnos'
$env:TURNOS_DB_PASSWORD = Read-Host 'Contraseña del rol turnos' -MaskInput
.\mvnw.cmd spring-boot:run
```

El contrato se sirve en `http://127.0.0.1:8080/openapi.yaml`. En otra consola, puedes reproducir una reserva y luego repetir la petición para observar el `409`.

```powershell
$api = 'http://127.0.0.1:8080/api/v1'
$room = (Invoke-RestMethod "$api/resources")[0]
$date = [DateTime]::UtcNow.AddHours(-5).AddDays(1).ToString('yyyy-MM-dd')
$available = Invoke-RestMethod "$api/resources/$($room.id)/availability?date=$date"
$body = @{
    resourceId = $room.id
    startsAt = $available.availableStarts[0]
} | ConvertTo-Json

Invoke-WebRequest "$api/reservations" -Method Post -ContentType 'application/json' -Body $body
Invoke-WebRequest "$api/reservations" -Method Post -ContentType 'application/json' -Body $body -SkipHttpErrorCheck
```

## Diseño

```mermaid
flowchart LR
    Cliente -->|HTTP y JSON| Controlador
    Controlador -->|Solicitud validada| Servicio
    Servicio -->|Horario y fecha válidos| Repositorio
    Repositorio -->|JDBC| PostgreSQL
```

Cada registro de `reservation` referencia una sala en `bookable_resource`. `TIMESTAMPTZ` permite comparar el mismo instante recibido con distintos desfases. La restricción `UNIQUE (resource_id, starts_at)` arbitra entre solicitudes simultáneas. La sentencia `INSERT ... ON CONFLICT ... DO NOTHING RETURNING` confirma la reserva en una sola operación. Si la inserción no devuelve una fila, la API responde `409`. Por eso la disponibilidad funciona como consulta y la confirmación se decide al escribir. [Referencia de PostgreSQL](https://www.postgresql.org/docs/18/sql-insert.html)

## Pruebas

Usa la base de pruebas para ejecutar comprobaciones HTTP con PostgreSQL real. Se cubren solicitudes simultáneas con distintos desfases para el mismo instante, turnos iguales en salas diferentes, horarios futuros, validación de reglas y recursos faltantes. La prueba simultánea comprueba un `201`, un `409`, una sola fila y la actualización de disponibilidad.

```powershell
$env:TURNOS_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:5432/turnos_test'
$env:TURNOS_TEST_DB_USER = 'turnos'
$env:TURNOS_TEST_DB_PASSWORD = Read-Host 'Contraseña del rol turnos' -MaskInput
.\mvnw.cmd verify
```

En Linux o macOS, usa `./mvnw` y exporta las variables equivalentes. El flujo de [GitHub Actions](.github/workflows/ci.yml) arranca una base PostgreSQL para cada ejecución.
