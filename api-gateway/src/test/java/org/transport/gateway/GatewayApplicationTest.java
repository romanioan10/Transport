package org.transport.gateway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import static org.assertj.core.api.Assertions.assertThat;
@SpringBootTest(properties={"app.identity=http://identity:8080","app.operations=http://operations:8080","app.notifications=http://notifications:8080"})
class GatewayApplicationTest {
    @Autowired RouteLocator routes;
    @Test void routesIncludeIndependentServicesAndNoInternalDirectory() {
        var ids=routes.getRoutes().map(r->r.getId()).collectList().block();
        assertThat(ids).contains("identity","operations","notifications").doesNotContain("internal");
    }
}
