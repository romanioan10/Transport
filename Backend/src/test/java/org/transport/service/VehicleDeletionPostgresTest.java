package org.transport.service;
import org.springframework.boot.test.context.TestConfiguration;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.transport.dto.requests.AssignVehicleRequest;
import org.transport.exception.BadRequestException;
import org.transport.model.User;
import org.transport.model.UserRole;
import org.transport.model.UserStatus;
import org.transport.model.UserVehicle;
import org.transport.model.Vehicle;
import org.transport.repository.UserRepository;
import org.transport.repository.UserVehicleRepository;
import org.transport.repository.VehicleRepository;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

/** Real PostgreSQL transactions in a unique schema, removed after the suite. */
@EnabledIfEnvironmentVariable(named = "TEST_DATABASE_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class VehicleDeletionPostgresTest {

    private final String schema = "vehicle_delete_test_" + UUID.randomUUID().toString().replace("-", "");
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate database;
    private boolean schemaCreated;
    private VehicleRepository vehicles;
    private UserRepository users;
    private UserVehicleRepository assignments;
    private VehicleService vehicleService;
    private AssignmentService assignmentService;

    @BeforeAll
    void startPersistence() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                System.getenv("TEST_DATABASE_URL"),
                System.getenv().getOrDefault("TEST_DATABASE_USERNAME", "myuser"),
                System.getenv().getOrDefault("TEST_DATABASE_PASSWORD", "secret"));
        database = new JdbcTemplate(dataSource);
        database.execute("create schema " + schema);
        schemaCreated = true;
        dataSource.setSchema(schema);
        assertThat(database.queryForObject("select current_schema()", String.class)).isEqualTo(schema);

        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> dataSource);
        context.register(PersistenceConfig.class);
        context.refresh();
        vehicles = context.getBean(VehicleRepository.class);
        users = context.getBean(UserRepository.class);
        assignments = context.getBean(UserVehicleRepository.class);
        vehicleService = context.getBean(VehicleService.class);
        assignmentService = context.getBean(AssignmentService.class);
    }

    @AfterAll
    void stopPersistence() {
        try {
            if (context != null) {
                context.close();
            }
        } finally {
            if (schemaCreated) {
                database.execute("drop schema " + schema + " cascade");
            }
        }
    }

    @Test
    void assignmentHistoryPreventsDeletionAndPreservesDriverAndOtherAssignments() {
        User driver = createDriver();
        Vehicle vehicle = createVehicle();
        assign(vehicle, driver);
        assignmentService.unassignDriver(vehicle.getId());
        assign(vehicle, driver);
        assignmentService.unassignDriver(vehicle.getId());
        assertThat(assignments.findByVehicleOrderByAssignedAtDesc(vehicle)).hasSize(2);

        Vehicle otherVehicle = createVehicle();
        assign(otherVehicle, driver);

        assertThatThrownBy(() -> vehicleService.deleteVehicle(vehicle.getId()))
                .isInstanceOf(org.transport.exception.ConflictException.class);

        assertThat(vehicles.existsById(vehicle.getId())).isTrue();
        assertThat(assignments.findByVehicleOrderByAssignedAtDesc(vehicle)).hasSize(2);
        assertThat(users.existsById(driver.getId())).isTrue();
        assertThat(vehicles.existsById(otherVehicle.getId())).isTrue();
        assertThat(assignments.findByVehicleAndActiveTrue(otherVehicle)).isPresent();
        assertThat(assignments.findByUserOrderByAssignedAtDesc(driver)).hasSize(3);
    }

    @Test
    void activeAssignmentPreventsDeletionAndPreservesAllHistory() {
        User driver = createDriver();
        Vehicle vehicle = createVehicle();
        assign(vehicle, driver);
        assignmentService.unassignDriver(vehicle.getId());
        assign(vehicle, driver);
        var historyIds = assignments.findByVehicleOrderByAssignedAtDesc(vehicle).stream()
                .map(UserVehicle::getId).toList();

        assertThatThrownBy(() -> vehicleService.deleteVehicle(vehicle.getId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unassign first");

        assertThat(vehicles.existsById(vehicle.getId())).isTrue();
        assertThat(assignments.findByVehicleAndActiveTrue(vehicle)).isPresent();
        assertThat(assignments.findByVehicleOrderByAssignedAtDesc(vehicle))
                .extracting(UserVehicle::getId).containsExactlyElementsOf(historyIds);
    }

    @Test
    void deletesVehicleThatHasNeverBeenAssigned() {
        Vehicle vehicle = createVehicle();

        vehicleService.deleteVehicle(vehicle.getId());

        assertThat(vehicles.existsById(vehicle.getId())).isFalse();
    }

    @Test
    void remainingForeignKeyRollsBackAssignmentCleanupAsWellAsVehicleDeletion() {
        User driver = createDriver();
        Vehicle vehicle = createVehicle();
        assign(vehicle, driver);
        assignmentService.unassignDriver(vehicle.getId());
        Long historyId = assignments.findByVehicleOrderByAssignedAtDesc(vehicle).getFirst().getId();
        database.execute("create table deletion_blockers (vehicle_id bigint references vehicles(id))");
        database.update("insert into deletion_blockers (vehicle_id) values (?)", vehicle.getId());

        assertThatThrownBy(() -> vehicleService.deleteVehicle(vehicle.getId()))
                .isInstanceOf(org.transport.exception.ConflictException.class);

        assertThat(vehicles.existsById(vehicle.getId())).isTrue();
        assertThat(assignments.findById(historyId)).isPresent();
        assertThat(users.existsById(driver.getId())).isTrue();
    }

    private User createDriver() {
        return users.save(User.builder().email(UUID.randomUUID() + "@example.com")
                .password("test-only-password").role(UserRole.DRIVER).status(UserStatus.ACTIVE).build());
    }

    private Vehicle createVehicle() {
        return vehicles.save(Vehicle.builder().licensePlate("TEST-" + UUID.randomUUID()).active(true).build());
    }

    private void assign(Vehicle vehicle, User driver) {
        assignmentService.assignDriverToVehicle(new AssignVehicleRequest(vehicle.getId(), driver.getId()));
    }

    @TestConfiguration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = VehicleRepository.class)
    @Import({VehicleService.class, AssignmentService.class})
    static class PersistenceConfig {
        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan("org.transport.model");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
            return new JpaTransactionManager(entityManagerFactory);
        }
    }
}
