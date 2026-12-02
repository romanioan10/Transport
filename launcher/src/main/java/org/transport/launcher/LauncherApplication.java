package org.transport.launcher;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** Local development supervisor. Each service runs its own executable JAR and JVM. */
public final class LauncherApplication {
    private final List<Process> children = new CopyOnWriteArrayList<>();
    private final Path root;
    private final Map<String, String> environment;
    private final BackendEndpoint endpoint;

    LauncherApplication(Path root, Map<String, String> environment) {
        this.root = root;
        this.environment = environment;
        this.endpoint = new BackendEndpoint(root.resolve(".transport-backend.properties"));
    }

    public static void main(String[] args) throws Exception {
        List<String> options = Arrays.asList(args);
        if (options.contains("--help")) {
            System.out.println("TransportApp backend launcher: [--skip-infrastructure]");
            System.out.println("Start the frontend separately: pnpm --dir frontend dev");
            System.out.println("Run from the repository root after mvn clean install. Ctrl+C stops child processes.");
            return;
        }
        for (String option : options) {
            // --skip-frontend remains an accepted no-op for older run configurations.
            if (!List.of("--skip-infrastructure", "--skip-frontend").contains(option)) {
                throw new IllegalArgumentException("Unknown launcher option: " + option);
            }
        }
        Path root = Path.of("").toAbsolutePath().normalize();
        Map<String, String> environment = loadEnvironment(root.resolve(".env"), System.getenv());
        LauncherApplication launcher = new LauncherApplication(root, environment);
        Thread shutdown = new Thread(launcher::stopChildren, "transport-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdown);
        try {
            launcher.run(options);
        } finally {
            launcher.stopChildren();
            try { Runtime.getRuntime().removeShutdownHook(shutdown); }
            catch (IllegalStateException ignored) { /* Shutdown is already in progress. */ }
        }
    }

    private void run(List<String> options) throws Exception {
        Path services = Path.of(LauncherApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .getParent().resolve("services");
        Map<String, Path> jars = new HashMap<>();
        for (String service : List.of("identity-service", "operations-service", "notification-service", "api-gateway")) {
            try (var files = Files.list(services)) {
                List<Path> matches = files.filter(p -> p.getFileName().toString().startsWith(service + "-")
                        && p.toString().endsWith(".jar")).toList();
                if (matches.size() != 1) throw new IOException("Expected one executable JAR for " + service + "; run mvn clean install first.");
                jars.put(service, matches.getFirst());
            } catch (java.nio.file.NoSuchFileException e) {
                throw new IOException("Service artifacts are missing; run mvn clean install from the repository root first.");
            }
        }
        requireSettings(environment);
        ServicePorts.preferred(environment); // Validate preferences before running setup commands.
        if (!options.contains("--skip-infrastructure")) {
            runCommand(List.of("docker", "compose", "-f", "docker-compose.yml", "-f", "infrastructure/development.compose.yml",
                    "up", "--detach", "--build", "--wait", "--wait-timeout", "180",
                    "postgres", "kafka-init", "rabbitmq", "manifest-function"), Map.of());
        }
        // Allocate after infrastructure starts, so its exposed ports are already in use.
        try (ServicePorts ports = ServicePorts.reserve(environment)) {
            Map<String, Map<String, String>> configurations = serviceEnvironments(environment, ports.values());
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
                startService("identity-service", java, jars, configurations, ports);
                waitHealthy(http, "identity-service", port(configurations, "identity-service"), "/api/actuator/health");
                startService("operations-service", java, jars, configurations, ports);
                startService("notification-service", java, jars, configurations, ports);
                startService("api-gateway", java, jars, configurations, ports);
                waitHealthy(http, "operations-service", port(configurations, "operations-service"), "/api/actuator/health");
                waitHealthy(http, "notification-service", port(configurations, "notification-service"), "/api/actuator/health");
                waitHealthy(http, "api-gateway", port(configurations, "api-gateway"), "/actuator/health");
            }
            String gateway = "http://127.0.0.1:" + port(configurations, "api-gateway");
            endpoint.publish(gateway);
            System.out.println("All backend services are healthy. Gateway: " + gateway + ". Ctrl+C stops the applications.");
            System.out.println("Start frontend separately: pnpm --dir frontend dev");
            System.out.println("Infrastructure remains running; stop it with docker compose stop.");
            CompletableFuture.anyOf(children.stream().map(Process::onExit).toArray(CompletableFuture[]::new)).join();
            throw new IOException("An application exited unexpectedly; stopping the other applications. See its logs above.");
        }
    }

    static Map<String, String> loadEnvironment(Path file, Map<String, String> process) throws IOException {
        Map<String, String> settings = new HashMap<>();
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file)) {
                line = line.strip().replaceFirst("^\\uFEFF", "");
                if (line.isEmpty() || line.startsWith("#")) continue;
                int separator = line.indexOf('=');
                if (separator <= 0) throw new IOException("Invalid .env entry; use NAME=value.");
                String key = line.substring(0, separator).strip();
                String value = line.substring(separator + 1).strip();
                if (!key.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new IOException("Invalid .env variable name.");
                if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")))) value = value.substring(1, value.length() - 1);
                settings.put(key, value);
            }
        }
        settings.putAll(process); // Explicit process settings take precedence over .env.
        return settings;
    }

    static void requireSettings(Map<String, String> settings) {
        for (String key : List.of("IDENTITY_DB_PASSWORD", "OPERATIONS_DB_PASSWORD", "NOTIFICATION_DB_PASSWORD",
                "JWT_SECRET", "SERVICE_TOKEN", "RABBITMQ_PASSWORD")) {
            if (settings.getOrDefault(key, "").isBlank()) {
                throw new IllegalArgumentException("Set " + key + " in root .env or your environment; see README setup instructions.");
            }
        }
    }

    static Map<String, Map<String, String>> serviceEnvironments(Map<String, String> settings) {
        return serviceEnvironments(settings, ServicePorts.preferred(settings));
    }

    static Map<String, Map<String, String>> serviceEnvironments(Map<String, String> settings, Map<String, Integer> ports) {
        Map<String, Map<String, String>> result = new HashMap<>();
        for (String service : List.of("identity", "operations", "notification")) {
            String prefix = service.toUpperCase(java.util.Locale.ROOT);
            Map<String, String> env = new HashMap<>();
            env.put("PORT", Integer.toString(ports.get(service + "-service")));
            env.put("DB_URL", settings.getOrDefault(prefix + "_DB_URL", "jdbc:postgresql://localhost:5434/" + service));
            env.put("DB_USERNAME", settings.getOrDefault(prefix + "_DB_USERNAME", service));
            env.put("DB_PASSWORD", settings.get(prefix + "_DB_PASSWORD"));
            env.put("IDENTITY_URL", "http://localhost:" + ports.get("identity-service") + "/api");
            env.put("KAFKA_BOOTSTRAP_SERVERS", settings.getOrDefault("KAFKA_BOOTSTRAP_SERVERS", "localhost:9094"));
            env.put("RABBITMQ_HOST", settings.getOrDefault("RABBITMQ_HOST", "localhost"));
            env.put("RABBITMQ_USER", settings.getOrDefault("RABBITMQ_USER", "transport"));
            result.put(service + "-service", env);
        }
        result.put("api-gateway", Map.of("PORT", Integer.toString(ports.get("api-gateway")),
                "IDENTITY_URL", "http://localhost:" + ports.get("identity-service"),
                "OPERATIONS_URL", "http://localhost:" + ports.get("operations-service"),
                "NOTIFICATION_URL", "http://localhost:" + ports.get("notification-service")));
        return result;
    }

    private void startService(String name, String java, Map<String, Path> jars,
                              Map<String, Map<String, String>> configurations, ServicePorts ports) throws IOException {
        System.out.println("Starting " + name + " on port " + configurations.get(name).get("PORT"));
        ports.release(name);
        start(List.of(java, "-jar", jars.get(name).toString()), configurations.get(name));
    }

    private static int port(Map<String, Map<String, String>> configurations, String service) {
        return Integer.parseInt(configurations.get(service).get("PORT"));
    }

    Process start(List<String> command, Map<String, String> overrides) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
        builder.environment().putAll(environment);
        builder.environment().putAll(overrides);
        Process child = builder.start();
        children.add(child);
        return child;
    }

    private void runCommand(List<String> command, Map<String, String> overrides) throws Exception {
        Process child = start(command, overrides);
        int exit = child.waitFor();
        children.remove(child);
        if (exit != 0) throw new IOException("Setup command failed with exit code " + exit + "; see logs above.");
    }

    private void waitHealthy(HttpClient http, String name, int port, String path) throws Exception {
        Instant deadline = Instant.now().plusSeconds(120);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(3)).build();
        while (Instant.now().isBefore(deadline)) {
            if (children.stream().anyMatch(p -> !p.isAlive())) throw new IOException("An application exited while starting " + name + "; see logs above.");
            try {
                if (http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200) return;
            } catch (IOException ignored) { /* Process is still booting. */ }
            Thread.sleep(500);
        }
        throw new IOException(name + " did not become healthy within 120 seconds.");
    }

    synchronized void stopChildren() {
        List<ProcessHandle> handles = new ArrayList<>();
        for (Process child : children.reversed()) {
            handles.addAll(child.descendants().toList().reversed());
            handles.add(child.toHandle());
        }
        handles.forEach(ProcessHandle::destroy);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        for (ProcessHandle handle : handles) {
            try { handle.onExit().get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS); }
            catch (Exception ignored) { if (handle.isAlive()) handle.destroyForcibly(); }
        }
        children.clear();
        endpoint.close();
    }
}
