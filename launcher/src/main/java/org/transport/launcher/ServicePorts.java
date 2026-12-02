package org.transport.launcher;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reserves distinct local ports until each child JVM is ready to bind its own socket. */
final class ServicePorts implements AutoCloseable {
    private final Map<String, Integer> ports = new LinkedHashMap<>();
    private final Map<String, ServerSocket> reservations = new LinkedHashMap<>();

    static Map<String, Integer> preferred(Map<String, String> settings) {
        Map<String, Integer> ports = new LinkedHashMap<>();
        ports.put("identity-service", configured(settings, "IDENTITY_PORT", 8081));
        ports.put("operations-service", configured(settings, "OPERATIONS_PORT", 8082));
        ports.put("notification-service", configured(settings, "NOTIFICATION_PORT", 8083));
        ports.put("api-gateway", configured(settings, "GATEWAY_PORT", 8080));
        return ports;
    }

    static ServicePorts reserve(Map<String, String> settings) throws IOException {
        ServicePorts allocation = new ServicePorts();
        try {
            Map<String, Integer> preferred = preferred(settings);
            // Protect available preferred ports before assigning any fallback ports.
            for (var entry : preferred.entrySet()) allocation.tryReserve(entry.getKey(), entry.getValue());
            for (var entry : preferred.entrySet()) {
                if (allocation.ports.containsKey(entry.getKey())) continue;
                int limit = Math.min(65535, entry.getValue() + 1000);
                for (int port = entry.getValue() + 1; port <= limit; port++) {
                    if (allocation.tryReserve(entry.getKey(), port)) break;
                }
                if (!allocation.ports.containsKey(entry.getKey())) {
                    throw new IOException("No available port for " + entry.getKey() + " near " + entry.getValue()
                            + "; choose another preferred port in root .env.");
                }
                System.out.println(entry.getKey() + ": port " + entry.getValue() + " is unavailable; using "
                        + allocation.ports.get(entry.getKey()) + ".");
            }
            return allocation;
        } catch (IOException | RuntimeException e) {
            allocation.close();
            throw e;
        }
    }

    Map<String, Integer> values() { return Map.copyOf(ports); }

    void release(String service) throws IOException {
        ServerSocket reservation = reservations.remove(service);
        if (reservation != null) reservation.close();
    }

    private boolean tryReserve(String service, int port) throws IOException {
        ServerSocket socket = new ServerSocket();
        try {
            socket.setReuseAddress(false);
            socket.bind(new InetSocketAddress(port));
            reservations.put(service, socket);
            ports.put(service, port);
            return true;
        } catch (SocketException e) {
            socket.close();
            return false; // Occupied or reserved by the OS (including Windows excluded ranges).
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    private static int configured(Map<String, String> settings, String key, int fallback) {
        try {
            int port = Integer.parseInt(settings.getOrDefault(key, Integer.toString(fallback)));
            if (port >= 1 && port <= 65535) return port;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException(key + " must be an integer between 1 and 65535.");
    }

    @Override public void close() {
        for (ServerSocket socket : reservations.values()) {
            try { socket.close(); } catch (IOException ignored) { }
        }
        reservations.clear();
    }
}
