package org.transport.dto.requests;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record CreateBookingRequest(@NotNull UUID tripId,
                                   @NotNull UUID pickupStopId,
                                   @NotNull UUID dropOffStopId,
                                   @NotNull @Positive Integer seatCount,
                                   @Size(max = 2000) String notes) {}
