package org.transport.service;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;
import org.transport.model.User;
import org.transport.repository.UserRepository;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Applies the real Flyway schema, validates every JPA mapping and tests outbox rollback. */
@EnabledIfEnvironmentVariable(named="TEST_DATABASE_URL",matches="jdbc:postgresql:.*")
class OperationsSchemaPostgresTest {
    @Test void migrationMatchesMappingsAndOutboxRollsBackWithBusinessTransaction() {
        String schema="migration_test_"+UUID.randomUUID().toString().replace("-","");
        var base=new DriverManagerDataSource(System.getenv("TEST_DATABASE_URL"),System.getenv("TEST_DATABASE_USERNAME"),System.getenv("TEST_DATABASE_PASSWORD"));
        var admin=new JdbcTemplate(base);
        admin.execute("create schema "+schema);
        LocalContainerEntityManagerFactoryBean factory=null;
        try {
            var ds=new DriverManagerDataSource(System.getenv("TEST_DATABASE_URL"),System.getenv("TEST_DATABASE_USERNAME"),System.getenv("TEST_DATABASE_PASSWORD"));
            ds.setSchema(schema);
            Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema).load().migrate();
            factory=new LocalContainerEntityManagerFactoryBean();factory.setDataSource(ds);
            factory.setPackagesToScan("org.transport.model");factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto","validate",
                "hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
            factory.afterPropertiesSet();
            var jdbc=new JdbcTemplate(ds);
            var sender=new NotificationService(jdbc,new JsonMapper(),mock(UserRepository.class));
            new TransactionTemplate(new DataSourceTransactionManager(ds)).executeWithoutResult(status->{
                sender.send(User.builder().id(1L).build(),"BOOKING_CONFIRMED","Confirmed",UUID.randomUUID());
                assertThat(jdbc.queryForObject("select count(*) from event_outbox",Long.class)).isEqualTo(1);
                status.setRollbackOnly();
            });
            assertThat(jdbc.queryForObject("select count(*) from event_outbox",Long.class)).isZero();
        } finally {
            if(factory!=null)factory.destroy();
            admin.execute("drop schema "+schema+" cascade");
        }
    }
}
