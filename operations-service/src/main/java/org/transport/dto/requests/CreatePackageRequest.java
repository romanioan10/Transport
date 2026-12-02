package org.transport.dto.requests;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
public record CreatePackageRequest(@NotNull UUID tripId,
    @NotNull @Valid TripRequest.LocationRequest pickup,
    @NotNull @Valid TripRequest.LocationRequest delivery,
    @NotEmpty @Size(max=100) List<@NotNull @Valid Item> items,@Size(max=2000) String notes) {
    public record Item(@NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("100000") @Digits(integer=6,fraction=4) BigDecimal lengthCm,
        @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("100000") @Digits(integer=6,fraction=4) BigDecimal widthCm,
        @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("100000") @Digits(integer=6,fraction=4) BigDecimal heightCm,
        @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("1000000") @Digits(integer=7,fraction=4) BigDecimal weightKg,
        @Positive @Max(10000) Integer quantity,@Size(max=1000) String description) {}
}
