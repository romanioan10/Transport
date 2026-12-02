package org.transport.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@Setter
@Entity
@Table(name = "bookings", indexes = {
        @Index(name = "ix_bookings_trip_status", columnList = "trip_id,status"),
        @Index(name = "ix_bookings_client", columnList = "client_id")})
public class Booking extends UuidEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Trip trip;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User client;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private TripStop pickupStop;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private TripStop dropOffStop;
    @Column(nullable = false)
    private int seatCount;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status = BookingStatus.CONFIRMED;
    @Column(length = 2000)
    private String notes;
    @Column(precision = 12, scale = 2)
    private BigDecimal priceAmount;
    @Column(nullable = false, length = 3)
    private String currency = "EUR";
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;
}
