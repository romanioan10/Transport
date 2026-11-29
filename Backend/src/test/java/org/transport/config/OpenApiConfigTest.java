package org.transport.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class OpenApiConfigTest {
    @Test
    void publicOperationsExplicitlyOverrideDefaultBearerSecurity() {
        OpenAPI api = documented("/auth/login", "/auth/register", "/trips/available", "/trips/available/{id}");
        api.getPaths().values().forEach(path -> path.readOperations().forEach(operation ->
                assertThat(operation.getSecurity()).isEmpty()));
        assertThat(api.getPaths().get("/auth/login").getPost().getResponses()).containsKey("401");
        assertThat(api.getPaths().get("/trips/available").getGet().getResponses()).doesNotContainKeys("401", "403");
    }

    @Test
    void protectedOperationsHaveBearerErrorsGroupsAndBusinessDescriptions() {
        OpenAPI api = documented("/bookings", "/package-requests/{id}/status", "/notifications/{id}/read");
        var booking = api.getPaths().get("/bookings").getPost();
        assertThat(booking.getSecurity()).singleElement().satisfies(item -> assertThat(item).containsKey(OpenApiConfig.BEARER));
        assertThat(booking.getResponses()).containsKeys("400", "401", "403", "409", "500");
        assertThat(booking.getTags()).containsExactly("Bookings");
        assertThat(booking.getDescription()).contains("CLIENT", "trip lock");
        assertThat(api.getPaths().get("/package-requests/{id}/status").getPut().getDescription()).contains("volume and weight");
        assertThat(api.getComponents().getSchemas().get("ErrorResponse").getProperties()).containsKeys("message", "path", "fieldErrors");
    }

    @Test
    void compatibilityOperationsAreDeprecatedAndDoNotReplaceTripAssignments() {
        var operation = documented("/assignments").getPaths().get("/assignments").getGet();
        assertThat(operation.getDeprecated()).isTrue();
        assertThat(operation.getTags()).containsExactly("Legacy assignments");
    }

    private OpenAPI documented(String... paths) {
        var config = new OpenApiConfig();
        OpenAPI api = config.transportOpenApi().paths(new Paths());
        for (String path : paths) {
            var operation = new Operation().responses(new ApiResponses());
            var item = new PathItem();
            if (path.startsWith("/auth") || path.equals("/bookings")) item.post(operation);
            else if (path.endsWith("/status") || path.endsWith("/read")) item.put(operation);
            else item.get(operation);
            api.getPaths().addPathItem(path, item);
        }
        config.transportOperationContracts().customise(api);
        return api;
    }
}
