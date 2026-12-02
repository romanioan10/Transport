package org.transport.launcher;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BackendEndpointTest {
    @TempDir Path temporary;

    @Test void publishesGatewayAndRemovesItsOwnDiscoveryOnShutdown() throws Exception {
        Path file = temporary.resolve("backend.properties");
        BackendEndpoint endpoint = new BackendEndpoint(file);
        endpoint.publish("http://127.0.0.1:8084");
        assertEquals("pid=" + ProcessHandle.current().pid() + "\ngateway=http://127.0.0.1:8084\n", Files.readString(file));
        endpoint.close();
        assertFalse(Files.exists(file));
        endpoint.close();
    }

    @Test void olderLauncherDoesNotRemoveAnotherLaunchersEndpoint() throws Exception {
        Path file = temporary.resolve("backend.properties");
        BackendEndpoint first = new BackendEndpoint(file);
        BackendEndpoint second = new BackendEndpoint(file);
        first.publish("http://127.0.0.1:8084");
        second.publish("http://127.0.0.1:8085");
        first.close();
        assertTrue(Files.readString(file).contains("gateway=http://127.0.0.1:8085"));
        second.close();
    }
}
