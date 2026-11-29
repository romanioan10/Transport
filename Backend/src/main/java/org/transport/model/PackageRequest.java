package org.transport.model;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.util.*;
@Entity @Table(name="package_requests", indexes=@Index(name="ix_packages_trip_status",columnList="trip_id,status")) @Getter @Setter
public class PackageRequest extends UuidEntity {
    @ManyToOne(fetch=FetchType.LAZY,optional=false) private Trip trip;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) private User client;
    @Embedded @AttributeOverrides({@AttributeOverride(name="country",column=@Column(name="pickup_country")),@AttributeOverride(name="city",column=@Column(name="pickup_city")),@AttributeOverride(name="addressLine",column=@Column(name="pickup_address")),@AttributeOverride(name="label",column=@Column(name="pickup_label")),@AttributeOverride(name="latitude",column=@Column(name="pickup_latitude")),@AttributeOverride(name="longitude",column=@Column(name="pickup_longitude"))})
    private Location pickup;
    @Embedded @AttributeOverrides({@AttributeOverride(name="country",column=@Column(name="delivery_country")),@AttributeOverride(name="city",column=@Column(name="delivery_city")),@AttributeOverride(name="addressLine",column=@Column(name="delivery_address")),@AttributeOverride(name="label",column=@Column(name="delivery_label")),@AttributeOverride(name="latitude",column=@Column(name="delivery_latitude")),@AttributeOverride(name="longitude",column=@Column(name="delivery_longitude"))})
    private Location delivery;
    @OneToMany(mappedBy="request",cascade=CascadeType.ALL,orphanRemoval=true) private List<PackageItem> items=new ArrayList<>();
    @Enumerated(EnumType.STRING) @Column(nullable=false) private PackageStatus status=PackageStatus.PENDING;
    @Column(length=2000) private String notes;
    @Column(precision=12,scale=2) private BigDecimal priceAmount;
    @Column(nullable=false,length=3) private String currency="EUR";
    @Enumerated(EnumType.STRING) @Column(nullable=false) private PaymentStatus paymentStatus=PaymentStatus.UNPAID;
    public BigDecimal volume() { return items.stream().map(PackageItem::volume).reduce(BigDecimal.ZERO,BigDecimal::add); }
    public BigDecimal weight() { return items.stream().map(PackageItem::weight).reduce(BigDecimal.ZERO,BigDecimal::add); }
}
