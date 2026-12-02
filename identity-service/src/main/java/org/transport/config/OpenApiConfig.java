package org.transport.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/** Documentation only: SecurityConfig and service ownership checks enforce access. */
@Configuration
public class OpenApiConfig {
    public static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI transportOpenApi() {
        Components components = new Components().addSecuritySchemes(BEARER,
                new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                        .description("Sign in through POST /auth/login, then paste the returned token into Authorize."));
        components.addSchemas("ErrorResponse", new ObjectSchema()
                .addProperty("timestamp", new DateTimeSchema())
                .addProperty("status", new IntegerSchema().format("int32"))
                .addProperty("error", new StringSchema())
                .addProperty("message", new StringSchema())
                .addProperty("path", new StringSchema())
                .addProperty("fieldErrors", new MapSchema().additionalProperties(true)
                        .description("Invalid field paths mapped to validation message strings."))
                .required(List.of("timestamp", "status", "error", "message", "path")));
        Map.of("BadRequest", "Malformed input, invalid parameters, validation failure, or invalid business transition.",
                "Unauthorized", "Missing/invalid Bearer token, inactive account, or invalid login credentials.",
                "Forbidden", "The authenticated account lacks the required role or resource ownership.",
                "NotFound", "Resource not found; another user's notification is also reported as not found.",
                "Conflict", "Insufficient capacity, overlapping resources, retained history, duplicate data, or concurrent update.",
                "InternalError", "Unexpected server failure; implementation details are not returned.")
                .forEach((name, description) -> components.addResponses(name, new ApiResponse()
                        .description(description).content(new Content().addMediaType("application/json",
                                new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse"))))));
        return new OpenAPI().components(components)
                .info(new Info().title("Transport Management API").version("1.0")
                        .description("One transport application for accounts, fleet, trips, passenger bookings, packages and stored notifications. "
                                + "All paths are relative to the /api server context. Cargo dimensions are centimetres, volume is cm³, weight is kg. "
                                + "Prices are manual totals with an explicit currency; no online payment is performed."))
                .addSecurityItem(new SecurityRequirement().addList(BEARER))
                .tags(List.of(tag("Authentication", "Public client registration and sign-in."),
                        tag("Accounts", "Current profile and administrator account management."),
                        tag("Vehicles", "Administrator fleet management; used records retain history."),
                        tag("Trailers", "Administrator trailer capacity and operational status."),
                        tag("Driver availability", "Operational availability is separate from account status."),
                        tag("Drivers", "Signed-in driver's profile and standing vehicle assignment."),
                        tag("Trips", "Draft/publication, ordered stops, assignments, snapshots and lifecycle."),
                        tag("Bookings", "Client passenger reservations and manual payment records."),
                        tag("Packages", "Itemized cargo requests; only approved requests consume capacity."),
                        tag("Notifications", "Stored notifications scoped to the signed-in recipient."),
                        tag("Legacy assignments", "Compatibility/history API; prefer assignments on individual trips.")));
    }

    @Bean
    public OpenApiCustomizer transportOperationContracts() {
        return api -> {
            if (api.getPaths() == null) return;
            api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
                boolean publicOperation = isPublic(path, method);
                operation.setSecurity(publicOperation ? List.of() : List.of(new SecurityRequirement().addList(BEARER)));
                operation.setTags(List.of(group(path)));
                if (operation.getSummary() == null) operation.setSummary(summary(path, method));
                if (operation.getDescription() == null) operation.setDescription(access(path, method));
                if (path.startsWith("/assignments")) operation.setDeprecated(true);
                if (!publicOperation || path.equals("/auth/login")) error(operation.getResponses(), "401", "Unauthorized");
                if (!publicOperation) error(operation.getResponses(), "403", "Forbidden");
                if (method != PathItem.HttpMethod.GET || path.contains("{")) error(operation.getResponses(), "400", "BadRequest");
                if (path.contains("{")) error(operation.getResponses(), "404", "NotFound");
                if (method != PathItem.HttpMethod.GET && !path.equals("/auth/login")) error(operation.getResponses(), "409", "Conflict");
                error(operation.getResponses(), "500", "InternalError");
            }));
        };
    }

    private static Tag tag(String name, String description) { return new Tag().name(name).description(description); }
    private static void error(io.swagger.v3.oas.models.responses.ApiResponses responses, String code, String name) {
        responses.putIfAbsent(code, new ApiResponse().$ref("#/components/responses/" + name));
    }
    private static boolean isPublic(String path, PathItem.HttpMethod method) {
        return (method == PathItem.HttpMethod.POST && (path.equals("/auth/login") || path.equals("/auth/register")))
                || (method == PathItem.HttpMethod.GET && (path.equals("/trips/available")
                || path.equals("/trips/available/{id}") || path.equals("/actuator/health")));
    }
    private static String group(String path) {
        if (path.startsWith("/auth")) return "Authentication";
        if (path.startsWith("/users")) return "Accounts";
        if (path.startsWith("/driver-profiles")) return "Driver availability";
        if (path.startsWith("/drivers")) return "Drivers";
        if (path.startsWith("/vehicles")) return "Vehicles";
        if (path.startsWith("/trailers")) return "Trailers";
        if (path.startsWith("/assignments")) return "Legacy assignments";
        if (path.startsWith("/notifications")) return "Notifications";
        if (path.startsWith("/package-requests")) return "Packages";
        if (path.startsWith("/bookings") || path.endsWith("/bookings")) return "Bookings";
        return "Trips";
    }
    private static String access(String path, PathItem.HttpMethod method) {
        if (path.startsWith("/auth")) return path.endsWith("register")
                ? "Public. Registration always creates an active CLIENT account; role selection is not accepted."
                : "Public. Returns a Bearer JWT only for valid credentials and an active account. A stale Bearer header does not block login.";
        if (isPublic(path, method)) return "Public. Only future PLANNED trips are visible. Driver identity, contacts, vehicle and cargo manifests are excluded.";
        if (path.startsWith("/notifications")) return "Authenticated recipient only. Another recipient's notification returns 404. Mark-read is idempotent.";
        if (path.equals("/users/me")) return "Authenticated account's own profile. Password hashes are never returned.";
        if (path.startsWith("/vehicles") || path.startsWith("/trailers") || path.startsWith("/users")
                || path.startsWith("/driver-profiles") || path.startsWith("/assignments"))
            return "ADMIN only. History is retained: account deletion disables the account; referenced fleet resources must be deactivated instead of deleted.";
        if (path.startsWith("/drivers") || path.equals("/trips/mine")) return "DRIVER only. Returns only the signed-in driver's records.";
        if (path.startsWith("/package-requests")) {
            if (path.endsWith("/payment")) return "ADMIN only. Records the total manual price and payment status without reserving cargo.";
            if (path.endsWith("/status")) return "ADMIN approval/rejection/cancellation; a CLIENT may only cancel their own PENDING request. Approval requires a future PLANNED trip and enough remaining volume and weight. Pending/rejected/cancelled requests reserve nothing.";
            if (path.contains("/trip/")) return "ADMIN or assigned DRIVER only. Returns the trip's cargo manifest.";
            if (method == PathItem.HttpMethod.POST) return "CLIENT only. Requires an available trip. Per-item weight and dimensions are multiplied by quantity on the server. Pending requests consume no capacity.";
            return "ADMIN sees all requests; CLIENT sees only their own. Limited driver contact is returned only for APPROVED requests.";
        }
        if (path.startsWith("/bookings")) {
            if (path.endsWith("/payment")) return "ADMIN only. Manual total booking price; payment changes do not alter seat accounting.";
            if (path.endsWith("/cancel")) return "ADMIN or owning CLIENT. Clients may cancel only before departure on a PLANNED trip. Cancellation releases seats and preserves history.";
            if (method == PathItem.HttpMethod.POST) return "CLIENT only. Pickup must precede drop-off on the same available trip. Reservations are serialized by a trip lock; all confirmed bookings consume seats for the whole trip.";
            if (path.endsWith("/mine")) return "CLIENT only. Returns only the signed-in client's reservations.";
            if (path.equals("/bookings")) return "ADMIN only. Lists all passenger reservations.";
            return "ADMIN, owning CLIENT or assigned DRIVER. Other clients/drivers cannot read the reservation.";
        }
        if (path.endsWith("/status")) return "ADMIN manages allowed transitions. The assigned DRIVER may only start and complete the trip. Publication requires active, non-overlapping resources and complete route/schedule/capacity. Cancellation cancels active bookings and pending/approved packages transactionally.";
        if (path.endsWith("/bookings")) return "ADMIN or assigned DRIVER only. Passenger manifest includes client contact details.";
        if (path.equals("/trips") || method == PathItem.HttpMethod.PUT) return "ADMIN only. Assignments require active resources and non-overlapping schedules. Booking/package history locks the route and schedule; confirmed/approved capacity locks resource snapshots.";
        return "ADMIN or assigned DRIVER only. Operational details are not public.";
    }
    private static String summary(String path, PathItem.HttpMethod method) {
        return switch (method + " " + path) {
            case "POST /auth/login" -> "Sign in";
            case "POST /auth/register" -> "Register a client";
            case "GET /users/me" -> "Read my profile";
            case "PUT /users/me" -> "Update my profile";
            case "GET /users" -> "Search accounts";
            case "POST /users" -> "Create an account";
            case "GET /users/{id}" -> "Read an account";
            case "PUT /users/{id}" -> "Update account profile";
            case "DELETE /users/{id}" -> "Disable an account";
            case "PUT /users/{id}/role" -> "Change account role";
            case "PUT /users/{id}/status" -> "Change account status";
            case "GET /users/drivers" -> "List driver accounts";
            case "GET /users/clients" -> "List client accounts";
            case "GET /drivers/me" -> "Read my driver profile";
            case "GET /driver-profiles" -> "List driver availability";
            case "PUT /driver-profiles/{id}" -> "Update driver availability or temporary password";
            case "GET /vehicles" -> "Search vehicles";
            case "GET /vehicles/{id}" -> "Read a vehicle";
            case "POST /vehicles" -> "Create a vehicle";
            case "PUT /vehicles/{id}" -> "Update vehicle details";
            case "DELETE /vehicles/{id}" -> "Delete an unused vehicle";
            case "PUT /vehicles/{vehicleId}/status" -> "Activate or deactivate a vehicle";
            case "PUT /vehicles/{id}/operational-status" -> "Set vehicle operational status";
            case "GET /trailers" -> "List trailers";
            case "POST /trailers" -> "Create a trailer";
            case "PUT /trailers/{id}" -> "Update a trailer";
            case "DELETE /trailers/{id}" -> "Delete an unused trailer";
            case "GET /trips/available" -> "Browse available trips";
            case "GET /trips/available/{id}" -> "Read public trip availability";
            case "GET /trips" -> "List operational trips";
            case "GET /trips/mine" -> "List my assigned trips";
            case "POST /trips" -> "Create a draft trip";
            case "GET /trips/{id}" -> "Read operational trip details";
            case "PUT /trips/{id}" -> "Update a draft or scheduled trip";
            case "PUT /trips/{id}/status" -> "Publish, start, complete or cancel a trip";
            case "GET /trips/{id}/bookings" -> "Read the passenger manifest";
            case "GET /bookings" -> "List passenger bookings";
            case "POST /bookings" -> "Reserve passenger seats";
            case "GET /bookings/mine" -> "List my bookings";
            case "GET /bookings/{id}" -> "Read a booking";
            case "POST /bookings/{id}/cancel" -> "Cancel a booking";
            case "PUT /bookings/{id}/payment" -> "Record booking price and payment";
            case "GET /package-requests" -> "List accessible package requests";
            case "POST /package-requests" -> "Submit a package request";
            case "GET /package-requests/trip/{id}" -> "Read the cargo manifest";
            case "PUT /package-requests/{id}/status" -> "Review or cancel a package request";
            case "PUT /package-requests/{id}/payment" -> "Record package price and payment";
            case "GET /notifications" -> "Read my notification inbox";
            case "PUT /notifications/{id}/read" -> "Mark my notification read";
            default -> "Legacy assignment: " + method.name().toLowerCase() + " " + path;
        };
    }
}
