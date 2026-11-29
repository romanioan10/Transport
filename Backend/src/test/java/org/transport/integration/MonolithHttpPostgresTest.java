package org.transport.integration;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.transport.BackendApplication;
import org.transport.model.*;
import org.transport.repository.UserRepository;
import org.transport.support.PostgresTestDatabase;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** Real random-port HTTP, security, services, JPA and PostgreSQL; no mocked business components. */
@EnabledIfEnvironmentVariable(named = "TEST_DATABASE_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MonolithHttpPostgresTest {
    private static final String PASSWORD = "http-test-password-123";
    private final JsonMapper json = JsonMapper.builder().findAndAddModules().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private PostgresTestDatabase database;
    private ConfigurableApplicationContext context;
    private String base;
    private String admin;

    @BeforeAll
    void startApplication() throws Exception {
        database = new PostgresTestDatabase();
        context = new SpringApplicationBuilder(BackendApplication.class)
                .initializers(app -> ((GenericApplicationContext) app)
                        .registerBean("dataSource", DataSource.class, database::dataSource))
                .run("--server.address=127.0.0.1", "--server.port=0", "--server.servlet.context-path=/api",
                        "--spring.jpa.hibernate.ddl-auto=create", "--spring.jpa.open-in-view=false",
                        "--spring.jpa.properties.hibernate.default_schema=" + database.schema(),
                        "--spring.sql.init.mode=never",
                        "--spring.jmx.enabled=false", "--spring.main.banner-mode=off",
                        "--app.jwt.secret=http-test-only-signing-secret-at-least-32-bytes",
                        "--app.bootstrap-admin.enabled=false", "--logging.level.root=WARN",
                        "--app.cors.allowed-origins=http://localhost:5173");
        base = "http://127.0.0.1:" + ((ServletWebServerApplicationContext) context).getWebServer().getPort() + "/api";
        var users = context.getBean(UserRepository.class);
        var encoder = context.getBean(PasswordEncoder.class);
        users.saveAndFlush(User.builder().email("admin@http.test").password(encoder.encode(PASSWORD))
                .firstName("HTTP").lastName("Admin").role(UserRole.ADMIN).status(UserStatus.ACTIVE).build());
        admin = ok("POST", "/auth/login", null, Map.of("email", "admin@http.test", "password", PASSWORD)).path("token").asText();
    }

    @AfterAll
    void stopApplication() {
        try { if (context != null) context.close(); }
        finally { if (database != null) database.close(); }
    }

    @Test
    void registrationLoginAndPublicAvailabilityDoNotExposePrivateData() throws Exception {
        String client = client();
        JsonNode me = ok("GET", "/users/me", client, null);
        assertThat(me.path("role").asText()).isEqualTo("CLIENT");
        assertThat(me.has("password")).isFalse();
        request("GET", "/users/me", null, null, 401);
        request("GET", "/users", client, null, 403);
        request("POST", "/auth/login", null, Map.of("email", me.path("email").asText(), "password", "wrong"), 401);
        JsonNode details = trip(3, 1000, 10);
        JsonNode publicTrip = ok("GET", "/trips/available/" + tripId(details), null, null);
        assertThat(publicTrip.path("remainingSeats").asInt()).isEqualTo(3);
        for (String field : List.of("driver", "driverId", "vehicleId", "trailerId", "bookings", "packages"))
            assertThat(publicTrip.has(field)).as("public DTO must omit %s", field).isFalse();
        assertThat(ok("GET", "/actuator/health", null, null).path("status").asText()).isEqualTo("UP");
    }

    @Test
    void bookingFlowEnforcesOwnershipCapacityPaymentsAndCancellation() throws Exception {
        String owner = client();
        String other = client();
        JsonNode details = trip(2, 1000, 10);
        String id = tripId(details);
        JsonNode reservation = ok("POST", "/bookings", owner, booking(details, 2));
        String bookingId = reservation.path("id").asText();
        assertThat(ok("GET", "/trips/available/" + id, null, null).path("remainingSeats").asInt()).isZero();
        int notices = ok("GET", "/notifications", owner, null).size();
        request("POST", "/bookings", other, booking(details, 1), 409);
        assertThat(ok("GET", "/notifications", owner, null).size()).isEqualTo(notices);
        request("GET", "/bookings/" + bookingId, other, null, 403);
        request("POST", "/bookings/" + bookingId + "/cancel", other, null, 403);
        request("PUT", "/bookings/" + bookingId + "/payment", owner, payment(), 403);
        JsonNode paid = ok("PUT", "/bookings/" + bookingId + "/payment", admin, payment());
        assertThat(paid.path("paymentStatus").asText()).isEqualTo("PAID");
        assertThat(paid.path("priceAmount").decimalValue()).isEqualByComparingTo("125.50");
        ok("POST", "/bookings/" + bookingId + "/cancel", owner, null);
        int afterCancel = ok("GET", "/notifications", owner, null).size();
        ok("POST", "/bookings/" + bookingId + "/cancel", owner, null);
        assertThat(ok("GET", "/notifications", owner, null).size()).isEqualTo(afterCancel);
        assertThat(ok("GET", "/trips/available/" + id, null, null).path("remainingSeats").asInt()).isEqualTo(2);
        JsonNode replacement = ok("POST", "/bookings", other, booking(details, 1));
        ok("PUT", "/trips/" + id + "/status", admin, Map.of("status", "CANCELLED"));
        assertThat(ok("GET", "/bookings/" + replacement.path("id").asText(), other, null).path("status").asText()).isEqualTo("CANCELLED");
        request("GET", "/trips/available/" + id, null, null, 404);
    }

    @Test
    void packageFlowChecksBothLimitsAndNotificationOwnership() throws Exception {
        String owner = client();
        String other = client();
        JsonNode volumeTrip = trip(2, 1000, 100);
        JsonNode first = ok("POST", "/package-requests", owner, cargo(volumeTrip, 10, 1));
        JsonNode second = ok("POST", "/package-requests", other, cargo(volumeTrip, 1, 1));
        assertThat(ok("GET", "/trips/" + tripId(volumeTrip), admin, null).path("remainingCargoVolumeCm3").asDouble()).isEqualTo(1000);
        request("PUT", "/package-requests/" + first.path("id").asText() + "/status", owner, Map.of("status", "APPROVED"), 403);
        JsonNode approved = ok("PUT", "/package-requests/" + first.path("id").asText() + "/status", admin, Map.of("status", "APPROVED"));
        assertThat(approved.path("driver").isNull()).isFalse();
        request("PUT", "/package-requests/" + second.path("id").asText() + "/status", admin, Map.of("status", "APPROVED"), 409);
        assertThat(ok("GET", "/package-requests", other, null).toString()).doesNotContain(first.path("id").asText());
        JsonNode rejected = ok("POST", "/package-requests", owner, cargo(volumeTrip, 100, 100));
        ok("PUT", "/package-requests/" + rejected.path("id").asText() + "/status", admin, Map.of("status", "REJECTED"));
        ok("PUT", "/package-requests/" + second.path("id").asText() + "/status", other, Map.of("status", "CANCELLED"));
        JsonNode unchanged = ok("GET", "/trips/" + tripId(volumeTrip), admin, null);
        assertThat(unchanged.path("remainingCargoVolumeCm3").asDouble()).isZero();
        assertThat(unchanged.path("remainingCargoWeightKg").asDouble()).isEqualTo(99);
        JsonNode weightTrip = trip(2, 100000, 1);
        JsonNode heavy = ok("POST", "/package-requests", owner, cargo(weightTrip, 1, 1));
        JsonNode excess = ok("POST", "/package-requests", other, cargo(weightTrip, 1, 0.1));
        ok("PUT", "/package-requests/" + heavy.path("id").asText() + "/status", admin, Map.of("status", "APPROVED"));
        request("PUT", "/package-requests/" + excess.path("id").asText() + "/status", admin, Map.of("status", "APPROVED"), 409);
        JsonNode inbox = ok("GET", "/notifications", owner, null);
        String noticeId = inbox.get(0).path("id").asText();
        request("PUT", "/notifications/" + noticeId + "/read", other, null, 404);
        assertThat(ok("PUT", "/notifications/" + noticeId + "/read", owner, null).path("read").asBoolean()).isTrue();
        assertThat(ok("PUT", "/notifications/" + noticeId + "/read", owner, null).path("read").asBoolean()).isTrue();
        ok("PUT", "/trips/" + tripId(volumeTrip) + "/status", admin, Map.of("status", "CANCELLED"));
        assertThat(ok("GET", "/trips/" + tripId(volumeTrip), admin, null).path("remainingCargoVolumeCm3").asDouble()).isEqualTo(1000);
    }

    @Test
    void onlyAssignedDriverCanReadManifestsAndStartAndCompleteTrips() throws Exception {
        JsonNode details = trip(2, 1000, 10);
        String id = tripId(details);
        String driver = driverLogin(details);
        String foreignDriver = driverLogin(trip(2, 1000, 10));
        String owner = client();
        JsonNode reservation = ok("POST", "/bookings", owner, booking(details, 1));
        assertThat(ok("GET", "/trips/" + id + "/bookings", driver, null).size()).isEqualTo(1);
        request("GET", "/trips/" + id + "/bookings", foreignDriver, null, 403);
        request("PUT", "/trips/" + id + "/status", foreignDriver, Map.of("status", "IN_PROGRESS"), 403);
        request("PUT", "/trips/" + id + "/status", driver, Map.of("status", "CANCELLED"), 403);
        assertThat(ok("PUT", "/trips/" + id + "/status", driver, Map.of("status", "IN_PROGRESS"))
                .path("trip").path("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(ok("PUT", "/trips/" + id + "/status", driver, Map.of("status", "COMPLETED"))
                .path("trip").path("status").asText()).isEqualTo("COMPLETED");
        request("POST", "/bookings/" + reservation.path("id").asText() + "/cancel", owner, null, 400);
        request("GET", "/trips/available/" + id, null, null, 404);
    }

    @Test
    void existingJwtReflectsAccountDisableAndRoleChangesImmediately() throws Exception {
        String token = client();
        String id = ok("GET", "/users/me", token, null).path("id").asText();
        ok("PUT", "/users/" + id + "/status", admin, Map.of("status", "DISABLED"));
        request("GET", "/users/me", token, null, 401);
        ok("PUT", "/users/" + id + "/status", admin, Map.of("status", "ACTIVE"));
        assertThat(ok("GET", "/users/me", token, null).path("status").asText()).isEqualTo("ACTIVE");
        request("GET", "/trips/mine", token, null, 403);
        ok("PUT", "/users/" + id + "/role", admin, Map.of("role", "DRIVER"));
        assertThat(ok("GET", "/trips/mine", token, null).isArray()).isTrue();
        request("GET", "/bookings/mine", token, null, 403);
    }

    @Test
    void generatedOpenApiDocumentsBearerPublicOverridesAndErrors() throws Exception {
        JsonNode api = ok("GET", "/v3/api-docs", null, null);
        assertThat(api.path("info").path("title").asText()).isEqualTo("Transport Management API");
        assertThat(api.at("/components/securitySchemes/bearerAuth/scheme").asText()).isEqualTo("bearer");
        assertThat(api.at("/paths/~1auth~1login/post/security").size()).isZero();
        assertThat(api.at("/paths/~1trips~1available/get/security").isArray()).isTrue();
        assertThat(api.at("/paths/~1bookings/post/security/0/bearerAuth").isArray()).isTrue();
        assertThat(api.at("/paths/~1bookings/post/responses/409/$ref").asText()).isEqualTo("#/components/responses/Conflict");
        assertThat(api.at("/components/schemas/ErrorResponse/properties/fieldErrors").isMissingNode()).isFalse();
        api.path("paths").properties().forEach(path -> path.getValue().properties().forEach(operation -> {
            if (Set.of("get", "post", "put", "delete").contains(operation.getKey()))
                assertThat(operation.getValue().path("summary").asText()).isNotBlank();
        }));
    }

    @Test
    void malformedRequestsAndRoutingFailuresKeepTheirHttpMeaning() throws Exception {
        request("GET", "/trips/not-a-uuid", admin, null, 400);
        request("GET", "/no-such-route", admin, null, 404);
        HttpResponse<String> wrongMethod = request("PUT", "/auth/login", null, Map.of(), 405);
        assertThat(wrongMethod.headers().firstValue("Allow").orElse("")).contains("POST");
        var malformed = HttpRequest.newBuilder(URI.create(base + "/auth/login"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{"))
                .timeout(Duration.ofSeconds(20)).build();
        assertThat(http.send(malformed, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(400);
        var wrongContentType = HttpRequest.newBuilder(URI.create(base + "/auth/login"))
                .header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString("not JSON")).build();
        assertThat(http.send(wrongContentType, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(415);
        var preflight = HttpRequest.newBuilder(URI.create(base + "/auth/login"))
                .header("Origin", "http://localhost:5173").header("Access-Control-Request-Method", "POST")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build();
        var response = http.send(preflight, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains("http://localhost:5173");
    }

    private String client() throws Exception {
        return ok("POST", "/auth/register", null, Map.of("email", UUID.randomUUID() + "@http.test",
                "password", PASSWORD, "firstName", "HTTP", "lastName", "Client")).path("token").asText();
    }

    private String driverLogin(JsonNode details) throws Exception {
        return ok("POST", "/auth/login", null, Map.of("email", details.path("driver").path("email").asText(),
                "password", PASSWORD)).path("token").asText();
    }

    private JsonNode trip(int seats, double volume, double weight) throws Exception {
        String unique = UUID.randomUUID().toString();
        JsonNode driver = ok("POST", "/users", admin, Map.of("email", unique + "@driver.http.test", "password", PASSWORD,
                "firstName", "HTTP", "lastName", "Driver", "role", "DRIVER", "status", "ACTIVE"));
        JsonNode vehicle = ok("POST", "/vehicles", admin, Map.of("licensePlate", "HTTP-" + unique, "model", "Test van",
                "passengerCapacity", seats, "capacityVolume", volume, "capacityWeight", weight));
        OffsetDateTime departure = OffsetDateTime.now().plusDays(14);
        JsonNode draft = ok("POST", "/trips", admin, Map.of("driverId", driver.path("id").asLong(), "vehicleId", vehicle.path("id").asLong(),
                "departureDateTime", departure.toString(), "estimatedArrivalDateTime", departure.plusHours(20).toString(),
                "stops", List.of(Map.of("stopOrder", 0, "type", "ORIGIN", "location", location("Cluj-Napoca", "Romania")),
                        Map.of("stopOrder", 1, "type", "DESTINATION", "location", location("Milano", "Italy")))));
        return ok("PUT", "/trips/" + tripId(draft) + "/status", admin, Map.of("status", "PLANNED"));
    }
    private Map<String, Object> location(String city, String country) { return Map.of("country", country, "city", city, "addressLine", "HTTP test station"); }
    private String tripId(JsonNode details) { return details.path("trip").path("id").asText(); }
    private Map<String, Object> booking(JsonNode details, int seats) {
        JsonNode trip = details.path("trip");
        return Map.of("tripId", trip.path("id").asText(), "pickupStopId", trip.path("stops").get(0).path("id").asText(),
                "dropOffStopId", trip.path("stops").get(1).path("id").asText(), "seatCount", seats);
    }
    private Map<String, Object> cargo(JsonNode details, double dimension, double weight) {
        return Map.of("tripId", tripId(details), "pickup", location("Cluj-Napoca", "Romania"), "delivery", location("Milano", "Italy"),
                "items", List.of(Map.of("lengthCm", dimension, "widthCm", dimension, "heightCm", dimension, "weightKg", weight, "quantity", 1)));
    }
    private Map<String, Object> payment() { return Map.of("priceAmount", 125.50, "currency", "EUR", "paymentStatus", "PAID"); }
    private JsonNode ok(String method, String path, String token, Object body) throws Exception {
        return json.readTree(request(method, path, token, body, 200).body());
    }
    private HttpResponse<String> request(String method, String path, String token, Object body, int expected) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(20));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        // Do not include successful response bodies: they can contain access tokens.
        assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(expected);
        return response;
    }
}
