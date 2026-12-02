package org.transport.model;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
@Entity @Table(name="package_items") @Getter @Setter
public class PackageItem extends UuidEntity {
    @ManyToOne(fetch=FetchType.LAZY,optional=false) private PackageRequest request;
    @Column(nullable=false,precision=20,scale=4) private BigDecimal lengthCm;
    @Column(nullable=false,precision=20,scale=4) private BigDecimal widthCm;
    @Column(nullable=false,precision=20,scale=4) private BigDecimal heightCm;
    @Column(nullable=false,precision=20,scale=4) private BigDecimal weightKg;
    @Column(nullable=false) private int quantity;
    @Column(length=1000) private String description;
    public BigDecimal volume() { return lengthCm.multiply(widthCm).multiply(heightCm).multiply(BigDecimal.valueOf(quantity)); }
    public BigDecimal weight() { return weightKg.multiply(BigDecimal.valueOf(quantity)); }
}
