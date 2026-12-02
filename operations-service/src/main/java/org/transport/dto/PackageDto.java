package org.transport.dto;
import org.transport.model.*;
import org.transport.dto.requests.TripRequest.LocationRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
public record PackageDto(UUID id,UUID tripId,UserDto client,LocationRequest pickup,LocationRequest delivery,
    List<Item> items,BigDecimal totalVolumeCm3,BigDecimal totalWeightKg,PackageStatus status,String notes,
    BigDecimal priceAmount,String currency,PaymentStatus paymentStatus,BookingDto.DriverContact driver,Instant createdAt) {
    public record Item(BigDecimal lengthCm,BigDecimal widthCm,BigDecimal heightCm,BigDecimal weightKg,int quantity,String description) {}
    public static PackageDto from(PackageRequest p) {
        User d=p.getTrip().getDriver();
        return new PackageDto(p.getId(),p.getTrip().getId(),UserDto.from(p.getClient()),LocationRequest.from(p.getPickup()),LocationRequest.from(p.getDelivery()),
            p.getItems().stream().map(i -> new Item(i.getLengthCm(),i.getWidthCm(),i.getHeightCm(),i.getWeightKg(),i.getQuantity(),i.getDescription())).toList(),p.volume(),p.weight(),p.getStatus(),p.getNotes(),p.getPriceAmount(),p.getCurrency(),p.getPaymentStatus(),
            p.getStatus()==PackageStatus.APPROVED && d!=null ? new BookingDto.DriverContact(d.getFirstName(),d.getLastName(),d.getPhoneNumber()):null,p.getCreatedAt());
    }
}
