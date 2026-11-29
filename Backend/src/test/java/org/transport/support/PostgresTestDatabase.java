package org.transport.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;

/** Owns one temporary schema; every test connection is checked before Hibernate can use it. */
public final class PostgresTestDatabase implements AutoCloseable {
    private final String schema = "http_test_" + UUID.randomUUID().toString().replace("-", "");
    private final DriverManagerDataSource connections;
    private final DataSource checked;
    private boolean created;

    public PostgresTestDatabase() {
        String url = System.getenv("TEST_DATABASE_URL");
        validateUrl(url);
        connections = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("TEST_DATABASE_USERNAME", "myuser"),
                System.getenv().getOrDefault("TEST_DATABASE_PASSWORD", "secret"));
        var properties = new Properties();
        properties.setProperty("options", "-c lock_timeout=5000 -c statement_timeout=15000");
        connections.setConnectionProperties(properties);
        new JdbcTemplate(connections).execute("create schema " + schema);
        created = true;
        connections.setSchema(schema);
        checked = new DelegatingDataSource(connections) {
            @Override public Connection getConnection() throws SQLException { return verify(super.getConnection()); }
            @Override public Connection getConnection(String username, String password) throws SQLException {
                return verify(super.getConnection(username, password));
            }
        };
        try { new JdbcTemplate(checked).queryForObject("select current_schema()", String.class); }
        catch (RuntimeException failure) { close(); throw failure; }
    }

    public static void validateUrl(String url) {
        if (url == null || !url.startsWith("jdbc:postgresql:")
                || url.matches("(?is).*[?&](currentschema|options)=.*")) {
            throw new IllegalArgumentException("TEST_DATABASE_URL must be PostgreSQL and must not set currentSchema or options; tests own their schema.");
        }
    }

    private Connection verify(Connection connection) throws SQLException {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("select current_schema()")) {
            if (!rows.next() || !schema.equals(rows.getString(1))) throw new SQLException("Test connection selected an unexpected schema");
            return connection;
        } catch (SQLException failure) {
            connection.close();
            throw failure;
        }
    }

    public DataSource dataSource() { return checked; }
    public String schema() { return schema; }

    @Override public void close() {
        if (created) {
            // The identifier is generated here, never supplied by a caller.
            new JdbcTemplate(connections).execute("drop schema " + schema + " cascade");
            created = false;
        }
    }
}
