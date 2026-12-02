package org.transport.service;

import org.junit.jupiter.api.Test;
import org.transport.dto.requests.UpdateVehicleRequest;
import org.transport.model.*;
import org.transport.repository.*;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class VehicleStatusTest {
    @Test void editingCapacitiesPreservesMaintenanceAndBlocksActiveAvailability() {
        var repository=mock(VehicleRepository.class);
        var assignments=mock(AssignmentService.class);
        var service=new VehicleService(repository,assignments,mock(UserVehicleRepository.class));
        Vehicle vehicle=Vehicle.builder().id(1L).licensePlate("TEST").active(true).build();
        vehicle.setStatus(ResourceStatus.MAINTENANCE);
        when(repository.findById(1L)).thenReturn(Optional.of(vehicle));
        when(repository.save(vehicle)).thenReturn(vehicle);
        var dto=service.updateVehicle(1L,new UpdateVehicleRequest("TEST","Van",1000000d,500d,false,8));
        assertThat(dto.status()).isEqualTo(ResourceStatus.MAINTENANCE);
        assertThat(dto.active()).isFalse();
        assertThat(dto.capacityVolume()).isEqualTo(1000000d);
    }

    @Test void explicitOperationalReactivationRestoresAvailabilityForLegacyVehicles() {
        var repository=mock(VehicleRepository.class);
        var service=new VehicleService(repository,mock(AssignmentService.class),mock(UserVehicleRepository.class));
        Vehicle vehicle=Vehicle.builder().id(1L).licensePlate("TEST").active(false).build();
        assertThat(vehicle.getStatus()).isEqualTo(ResourceStatus.INACTIVE);
        when(repository.findById(1L)).thenReturn(Optional.of(vehicle));
        when(repository.save(vehicle)).thenReturn(vehicle);
        assertThat(service.updateOperationalStatus(1L,ResourceStatus.ACTIVE).active()).isTrue();
    }
}
