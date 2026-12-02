package org.transport.dto;
import org.transport.model.*;
import java.util.UUID;
public record TrailerDto(UUID id, String registrationNumber, double volumeCapacityCm3, double weightCapacityKg, ResourceStatus status) {
    public static TrailerDto from(Trailer t) { return new TrailerDto(t.getId(),t.getRegistrationNumber(),t.getVolumeCapacityCm3(),t.getWeightCapacityKg(),t.getStatus()); }
}
