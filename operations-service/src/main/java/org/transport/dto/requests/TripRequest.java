package org.transport.dto.requests;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.transport.model.Location;
import org.transport.model.StopType;
import org.transport.model.TripStop;
import java.time.OffsetDateTime;
import java.util.List;

public record TripRequest(
        OffsetDateTime departureDateTime,
        OffsetDateTime estimatedArrivalDateTime,
        @Positive Long driverId,
        @Positive Long vehicleId,
        java.util.UUID trailerId,
        @Size(max = 50) List<@NotNull @Valid StopRequest> stops) {

    public TripRequest(OffsetDateTime departure, OffsetDateTime arrival, Long driver, Long vehicle, List<StopRequest> stops) {
        this(departure, arrival, driver, vehicle, null, stops);
    }

    public record StopRequest(@NotNull @PositiveOrZero Integer stopOrder,
                              @NotNull StopType type,
                              @NotNull @Valid LocationRequest location) {
        public static StopRequest from(TripStop stop) {
            return new StopRequest(stop.getStopOrder(), stop.getType(), LocationRequest.from(stop.getLocation()));
        }
    }

    public record LocationRequest(
            @NotBlank @Size(max = 100) String country,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 255) String addressLine,
            @Size(max = 100) String label,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude) {
        public Location toLocation() {
            return new Location(country, city, addressLine, label, latitude, longitude);
        }
        public static LocationRequest from(Location location) {
            return new LocationRequest(location.getCountry(), location.getCity(), location.getAddressLine(),
                    location.getLabel(), location.getLatitude(), location.getLongitude());
        }
    }
}
