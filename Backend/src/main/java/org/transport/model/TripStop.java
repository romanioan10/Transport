package org.transport.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "trip_stops", uniqueConstraints =
        @UniqueConstraint(name = "uk_trip_stop_order", columnNames = {"trip_id", "stop_order"}))
public class TripStop extends UuidEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Trip trip;
    @Column(name = "stop_order", nullable = false)
    private int stopOrder;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StopType type;
    @Embedded
    private Location location;
}
