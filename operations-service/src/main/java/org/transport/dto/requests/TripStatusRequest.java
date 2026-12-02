package org.transport.dto.requests;

import jakarta.validation.constraints.NotNull;
import org.transport.model.TripStatus;

public record TripStatusRequest(@NotNull TripStatus status) {}
