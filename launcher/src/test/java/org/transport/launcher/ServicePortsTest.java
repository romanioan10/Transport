package org.transport.launcher;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServicePortsTest {
    @Test void occupiedPortsFallBackWithoutReusingAnyAllocatedPort() throws Exception {
        try (ServerSocket blocker = blockedPort()) {
            int occupied = blocker.getLocalPort();
            Map<String, String> settings = Map.of("IDENTITY_PORT", "" + occupied, "OPERATIONS_PORT", "" + occupied,
                    "NOTIFICATION_PORT", "" + occupied, "GATEWAY_PORT", "" + occupied);
            try (ServicePorts allocation = ServicePorts.reserve(settings)) {
                var ports = allocation.values();
                assertEquals(4, new HashSet<>(ports.values()).size());
                assertFalse(ports.containsValue(occupied));
                assertTrue(blocker.isBound() && !blocker.isClosed(), "The existing process is left alone");
                for (int port : ports.values()) {
                    assertThrows(IOException.class, () -> { try (ServerSocket ignored = new ServerSocket(port)) { } });
                }
                int gateway = ports.get("api-gateway");
                allocation.release("api-gateway");
                try (ServerSocket released = new ServerSocket(gateway)) { assertTrue(released.isBound()); }
            }
        }
    }

    @Test void identityFallbackDoesNotStealAnotherServicesPreferredPort() throws Exception {
        try (ServerSocket blocker = blockedPort(); ServerSocket nextProbe = blockedPortAfter(blocker.getLocalPort())) {
            int available = nextProbe.getLocalPort();
            nextProbe.close();
            var settings = Map.of("IDENTITY_PORT", "" + blocker.getLocalPort(), "OPERATIONS_PORT", "" + available);
            try (ServicePorts allocation = ServicePorts.reserve(settings)) {
                assertEquals(available, allocation.values().get("operations-service"));
                assertNotEquals(available, allocation.values().get("identity-service"));
            }
        }
    }

    @Test void selectedPortsReachEveryUpstreamUrlAndServiceEnvironment() {
        Map<String, Integer> ports = Map.of("identity-service", 18101, "operations-service", 18102,
                "notification-service", 18103, "api-gateway", 18100);
        Map<String, String> settings = new HashMap<>(Map.of("IDENTITY_DB_PASSWORD", "id-test",
                "OPERATIONS_DB_PASSWORD", "ops-test", "NOTIFICATION_DB_PASSWORD", "inbox-test"));
        var environments = LauncherApplication.serviceEnvironments(settings, ports);
        assertEquals("http://localhost:18101/api", environments.get("operations-service").get("IDENTITY_URL"));
        assertEquals("http://localhost:18101/api", environments.get("notification-service").get("IDENTITY_URL"));
        var gateway = environments.get("api-gateway");
        assertEquals("18100", gateway.get("PORT"));
        assertEquals("http://localhost:18101", gateway.get("IDENTITY_URL"));
        assertEquals("http://localhost:18102", gateway.get("OPERATIONS_URL"));
        assertEquals("http://localhost:18103", gateway.get("NOTIFICATION_URL"));
    }

    @Test void invalidPortPreferencesFailBeforeStartingProcesses() {
        for (String value : new String[]{"0", "65536", "oops"}) {
            var error = assertThrows(IllegalArgumentException.class,
                    () -> ServicePorts.reserve(Map.of("GATEWAY_PORT", value)));
            assertTrue(error.getMessage().contains("GATEWAY_PORT"));
        }
    }

    private static ServerSocket blockedPort() throws IOException { return blockedPortAfter(18079); }

    private static ServerSocket blockedPortAfter(int previous) throws IOException {
        for (int port = previous + 1; port < previous + 100; port++) {
            try { return new ServerSocket(port); } catch (IOException ignored) { }
        }
        throw new IOException("No available TCP test port");
    }
}
