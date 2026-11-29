package org.transport.config;

import java.net.InetAddress;
import java.net.ServerSocket;

import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortFallbackConfigTest {
    @Test
    void enablesFallbackOnlyForPort8080() {
        var factory = new TomcatServletWebServerFactory();
        var customizer = new PortFallbackConfig().portFallback();
        factory.setPort(0);
        customizer.customize(factory);
        assertEquals(TomcatServletWebServerFactory.DEFAULT_PROTOCOL, factory.getProtocol());
        factory.setPort(8080);
        customizer.customize(factory);
        assertEquals(PortFallbackConfig.SequentialPortProtocol.class.getName(), factory.getProtocol());
    }

    @Test
    void bindsAboveAnOccupiedPortAndReusesTheSelectedPortWhenFree() throws Exception {
        var loopback = InetAddress.getLoopbackAddress();
        var endpoint = new PortFallbackConfig.SequentialPortEndpoint();
        endpoint.setAddress(loopback);
        try (var occupied = new ServerSocket(0, 1, loopback)) {
            endpoint.setPort(occupied.getLocalPort());
            try {
                endpoint.init();
                int selected = endpoint.getLocalPort();
                assertTrue(selected > occupied.getLocalPort());
                endpoint.destroy();
                endpoint.init();
                assertEquals(selected, endpoint.getLocalPort());
            } finally {
                endpoint.destroy();
            }
        }
    }
}
