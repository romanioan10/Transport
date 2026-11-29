package org.transport.dto.requests;
import jakarta.validation.constraints.*;
import org.transport.model.ResourceStatus;
public record TrailerRequest(@NotBlank @Size(max=100) String registrationNumber,
    @NotNull @DecimalMin("0") @DecimalMax("1000000000000") Double volumeCapacityCm3,
    @NotNull @DecimalMin("0") @DecimalMax("1000000") Double weightCapacityKg,
    @NotNull ResourceStatus status) {}
