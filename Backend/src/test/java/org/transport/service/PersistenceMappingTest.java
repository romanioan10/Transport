package org.transport.service;

import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.transport.model.*;
import static org.assertj.core.api.Assertions.*;

/** Validate the full model without needing credentials or touching a database. */
class PersistenceMappingTest {
    @Test void allMonolithRelationshipsBuildAgainstThePostgresqlDialect() {
        Configuration config=new Configuration();
        for(Class<?> entity:new Class<?>[]{User.class,Vehicle.class,UserVehicle.class,DriverProfile.class,
                ClientProfile.class,Trailer.class,Trip.class,TripStop.class,Booking.class,
                PackageRequest.class,PackageItem.class,Notification.class}) config.addAnnotatedClass(entity);
        config.setProperty("hibernate.dialect","org.hibernate.dialect.PostgreSQLDialect");
        config.setProperty("hibernate.boot.allow_jdbc_metadata_access","false");
        config.setProperty("hibernate.hbm2ddl.auto","none");
        config.setProperty("hibernate.connection.provider_class","org.hibernate.engine.jdbc.connections.internal.UserSuppliedConnectionProviderImpl");
        try(var factory=config.buildSessionFactory()) {
            assertThat(factory.getMetamodel().getEntities()).hasSize(12);
        }
    }
}
