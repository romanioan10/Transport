package org.transport.model;

import jakarta.persistence.*;
import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Getter
@Setter
@Table(name = "vehicles")
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String licensePlate;

    private String model;

    private Integer passengerCapacity;
    private Double capacityVolume;
    private Double capacityWeight;

    @Column(nullable = false)
    private boolean active = true;

    @Enumerated(EnumType.STRING)
    private ResourceStatus status;

    @org.hibernate.annotations.CreationTimestamp
    @Column(updatable=false)
    private java.time.Instant createdAt;

    @org.hibernate.annotations.UpdateTimestamp
    private java.time.Instant updatedAt;

    public ResourceStatus getStatus() {
        return status == null ? (active ? ResourceStatus.ACTIVE : ResourceStatus.INACTIVE) : status;
    }

    public boolean isActive() { return active && getStatus() == ResourceStatus.ACTIVE; }

    public void setActive(boolean value) {
        active = value;
        status = value ? ResourceStatus.ACTIVE : ResourceStatus.INACTIVE;
    }

    public void setStatus(ResourceStatus value) {
        status = value;
        active = value == ResourceStatus.ACTIVE;
    }
}