package org.transport.model;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
@Entity @Table(name="driver_profiles") @Getter @Setter
public class DriverProfile extends UuidEntity {
    @OneToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(unique=true,nullable=false) private User user;
    @Column(nullable=false) private boolean active=true;
}
