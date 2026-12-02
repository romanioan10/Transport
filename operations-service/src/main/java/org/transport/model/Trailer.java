package org.transport.model;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
@Entity @Table(name = "trailers") @Getter @Setter
public class Trailer extends UuidEntity {
    @Column(nullable=false, unique=true) private String registrationNumber;
    @Column(nullable=false) private double volumeCapacityCm3;
    @Column(nullable=false) private double weightCapacityKg;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private ResourceStatus status = ResourceStatus.ACTIVE;
}
