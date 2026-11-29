package org.transport.support;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PostgresTestDatabaseTest {
    @Test
    void requiresExplicitPostgresUrlAndExclusiveSchemaControl() {
        assertThatThrownBy(() -> PostgresTestDatabase.validateUrl(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PostgresTestDatabase.validateUrl("jdbc:h2:mem:test")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PostgresTestDatabase.validateUrl("jdbc:postgresql://localhost/db?currentSchema=public"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PostgresTestDatabase.validateUrl("jdbc:postgresql://localhost/db?sslmode=disable&options=anything"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> PostgresTestDatabase.validateUrl("jdbc:postgresql://localhost:5433/logistics?sslmode=disable"))
                .doesNotThrowAnyException();
    }
}
