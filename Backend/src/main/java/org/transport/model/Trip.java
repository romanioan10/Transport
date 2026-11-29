package org.transport.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "trips", indexes = {
        @Index(name = "ix_trips_driver_schedule", columnList = "driver_id,status,departure_date_time"),
        @Index(name = "ix_trips_vehicle_schedule", columnList = "vehicle_id,status,departure_date_time")})
public class Trip extends UuidEntity {
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TripStatus status = TripStatus.DRAFT;

    @Column(name = "departure_date_time")
    private OffsetDateTime departureDateTime;
    @Column(name = "estimated_arrival_date_time")
    private OffsetDateTime estimatedArrivalDateTime;

    @ManyToOne(fetch = FetchType.LAZY)
    private User driver;
    @ManyToOne(fetch = FetchType.LAZY)
    private Vehicle vehicle;
    @ManyToOne(fetch = FetchType.LAZY)
    private Trailer trailer;

    private Integer passengerCapacity;
    private Double cargoVolumeCapacity;
    private Double cargoWeightCapacity;

    @OneToMany(mappedBy = "trip", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("stopOrder ASC")
    private List<TripStop> stops = new ArrayList<>();
}
