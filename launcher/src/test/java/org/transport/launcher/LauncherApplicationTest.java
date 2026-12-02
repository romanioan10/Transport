package org.transport.launcher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class LauncherApplicationTest {
    @TempDir Path temporary;

    @Test void processEnvironmentOverridesDotenvAndQuotedSecretsRemainIntact() throws Exception {
        Path dotenv = temporary.resolve(".env");
        Files.writeString(dotenv, "\uFEFF# comment\nJWT_SECRET='file=a=b=='\nAPP_PORT=5173\nSERVICE_TOKEN=\"quoted=value==\"\n");
        Map<String, String> env = LauncherApplication.loadEnvironment(dotenv, Map.of("APP_PORT", "5200"));
        assertEquals("file=a=b==", env.get("JWT_SECRET"));
        assertEquals("quoted=value==", env.get("SERVICE_TOKEN"));
        assertEquals("5200", env.get("APP_PORT"));
    }

    @Test void eachServiceGetsItsOwnDatabaseAndPortDespiteGenericParentSettings() {
        Map<String, String> env = settings();
        env.put("PORT", "9999");
        env.put("DB_PASSWORD", "wrong-global-password");
        var services = LauncherApplication.serviceEnvironments(env);
        assertEquals("8081", services.get("identity-service").get("PORT"));
        assertEquals("8082", services.get("operations-service").get("PORT"));
        assertEquals("8083", services.get("notification-service").get("PORT"));
        assertEquals("8080", services.get("api-gateway").get("PORT"));
        for (String service : List.of("identity", "operations", "notification")) {
            var configuration = services.get(service + "-service");
            assertEquals("jdbc:postgresql://localhost:5434/" + service, configuration.get("DB_URL"));
            assertEquals(service, configuration.get("DB_USERNAME"));
            assertEquals(service + "-password", configuration.get("DB_PASSWORD"));
        }
        assertEquals("http://localhost:8081", services.get("api-gateway").get("IDENTITY_URL"));
        assertEquals("http://localhost:8081/api", services.get("operations-service").get("IDENTITY_URL"));
    }

    @Test void missingConfigurationNamesTheSettingWithoutLeakingValues() {
        Map<String, String> env = settings();
        env.remove("JWT_SECRET");
        var error = assertThrows(IllegalArgumentException.class, () -> LauncherApplication.requireSettings(env));
        assertTrue(error.getMessage().contains("JWT_SECRET"));
        assertFalse(error.getMessage().contains("identity-password"));
    }

    @Test void supervisorStopsAllChildrenAndCleanupIsRepeatable() throws Exception {
        LauncherApplication launcher = new LauncherApplication(temporary, Map.of());
        String javaExecutable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = Path.of(SleepingChild.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        Path firstReady = temporary.resolve("first-ready");
        Path secondReady = temporary.resolve("second-ready");
        Process first = launcher.start(List.of(javaExecutable, "-cp", classpath, SleepingChild.class.getName(), firstReady.toString()), Map.of());
        Process second = launcher.start(List.of(javaExecutable, "-cp", classpath, SleepingChild.class.getName(), secondReady.toString()), Map.of());
        try {
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
            while ((!Files.exists(firstReady) || !Files.exists(secondReady)) && System.nanoTime() < deadline) Thread.sleep(50);
            assertTrue(Files.exists(firstReady), "First child reached its main method");
            assertTrue(Files.exists(secondReady), "Second child reached its main method");
            assertTrue(first.isAlive());
            assertTrue(second.isAlive());
            launcher.stopChildren();
            assertFalse(first.isAlive());
            assertFalse(second.isAlive());
            launcher.stopChildren();
        } finally { launcher.stopChildren(); }
    }

    public static class SleepingChild {
        public static void main(String[] args) throws Exception {
            Files.writeString(Path.of(args[0]), "ready");
            Thread.sleep(60_000);
        }
    }

    private static Map<String, String> settings() {
        Map<String, String> env = new HashMap<>(Map.of("JWT_SECRET", "test-jwt", "SERVICE_TOKEN", "test-token",
                "RABBITMQ_PASSWORD", "test-rabbit"));
        for (String service : List.of("identity", "operations", "notification")) {
            env.put(service.toUpperCase(java.util.Locale.ROOT) + "_DB_PASSWORD", service + "-password");
        }
        return env;
    }
}
