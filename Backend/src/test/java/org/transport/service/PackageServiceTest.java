package org.transport.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.transport.dto.requests.*;
import org.transport.exception.*;
import org.transport.model.*;
import org.transport.repository.*;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PackageServiceTest {
    PackageRequestRepository repository;
    TripRepository trips;
    UserService users;
    TripService tripService;
    NotificationService notifications;
    PackageService service;
    PackageRequest request;
    Trip trip;
    User admin,client;
    final org.springframework.security.core.Authentication auth=new UsernamePasswordAuthenticationToken("actor", "");

    @BeforeEach void setup() {
        repository=mock(PackageRequestRepository.class); trips=mock(TripRepository.class); users=mock(UserService.class);
        tripService=mock(TripService.class); notifications=mock(NotificationService.class);
        service=new PackageService(repository,trips,users,tripService,notifications,mock(EntityManager.class));
        admin=User.builder().id(1L).role(UserRole.ADMIN).status(UserStatus.ACTIVE).build();
        client=User.builder().id(2L).role(UserRole.CLIENT).status(UserStatus.ACTIVE).build();
        trip=new Trip(); trip.setId(UUID.randomUUID());trip.setStatus(TripStatus.PLANNED);trip.setCargoVolumeCapacity(1000d);trip.setCargoWeightCapacity(10d);
        request=new PackageRequest();request.setId(UUID.randomUUID());request.setTrip(trip);request.setClient(client);
        request.setPickup(new Location("Romania","Cluj","Street",null,null,null));request.setDelivery(new Location("Italy","Rome","Street",null,null,null));
        request.getItems().add(item("10","10","10","10",1));
        when(repository.findById(request.getId())).thenReturn(Optional.of(request));
        when(trips.findForUpdateById(trip.getId())).thenReturn(Optional.of(trip));
        when(tripService.isAvailable(trip)).thenReturn(true);
        when(users.getCurrentUserEntity(auth)).thenReturn(admin);
    }
    @Test void computesItemVolumeAndPerItemWeightWithQuantity() {
        var item=item("10.5","20","30","2.25",3);
        assertThat(item.volume()).isEqualByComparingTo("18900");
        assertThat(item.weight()).isEqualByComparingTo("6.75");
    }
    @Test void exactCapacityCanBeApproved() {
        assertThat(service.status(request.getId(),PackageStatus.APPROVED,auth).status()).isEqualTo(PackageStatus.APPROVED);
        verify(notifications).send(eq(client),eq("PACKAGE_APPROVED"),anyString(),eq(trip.getId()));
    }
    @Test void volumeOverflowIsRejectedWithoutNotification() {
        trip.setCargoVolumeCapacity(999d);
        assertThatThrownBy(()->service.status(request.getId(),PackageStatus.APPROVED,auth)).isInstanceOf(ConflictException.class);
        assertThat(request.getStatus()).isEqualTo(PackageStatus.PENDING);verifyNoInteractions(notifications);
    }
    @Test void weightOverflowIsRejected() {
        trip.setCargoWeightCapacity(9d);
        assertThatThrownBy(()->service.status(request.getId(),PackageStatus.APPROVED,auth)).isInstanceOf(ConflictException.class);
    }
    @Test void existingApprovedRequestsConsumeCapacity() {
        when(repository.findByTripIdAndStatus(trip.getId(),PackageStatus.APPROVED)).thenReturn(List.of(request));
        assertThatThrownBy(()->service.status(request.getId(),PackageStatus.APPROVED,auth)).isInstanceOf(ConflictException.class);
    }
    @Test void nonApprovedRecordsAreExcludedFromCapacityQuery() {
        service.status(request.getId(),PackageStatus.APPROVED,auth);
        verify(repository).findByTripIdAndStatus(trip.getId(),PackageStatus.APPROVED);
        verify(repository,never()).findByTripIdAndStatus(trip.getId(),PackageStatus.PENDING);
    }
    @Test void clientCannotApproveOrCancelAnotherClientsRequest() {
        when(users.getCurrentUserEntity(auth)).thenReturn(client);
        assertThatThrownBy(()->service.status(request.getId(),PackageStatus.APPROVED,auth)).isInstanceOf(AccessDeniedException.class);
        request.setClient(User.builder().id(99L).build());
        assertThatThrownBy(()->service.status(request.getId(),PackageStatus.CANCELLED,auth)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void ownerCanCancelPendingButApprovedRequiresAdmin() {
        when(users.getCurrentUserEntity(auth)).thenReturn(client);
        assertThat(service.status(request.getId(),PackageStatus.CANCELLED,auth).status()).isEqualTo(PackageStatus.CANCELLED);
        request.setStatus(PackageStatus.APPROVED);
        assertThatThrownBy(()->service.status(request.getId(),PackageStatus.CANCELLED,auth)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void closedTripCannotApprove() {
        when(tripService.isAvailable(trip)).thenReturn(false);
        assertThatThrownBy(()->service.status(request.getId(),PackageStatus.APPROVED,auth)).isInstanceOf(BadRequestException.class);
    }
    @Test void pendingRequestDoesNotCheckOrReserveCapacity() {
        when(users.getCurrentUserEntity(auth)).thenReturn(client);
        when(repository.saveAndFlush(any())).thenAnswer(c->c.getArgument(0));
        var location=new TripRequest.LocationRequest("Romania","Cluj","Address",null,null,null);
        var input=new CreatePackageRequest(trip.getId(),location,location,List.of(new CreatePackageRequest.Item(new BigDecimal("20"),new BigDecimal("20"),new BigDecimal("20"),new BigDecimal("50"),null,null)),null);
        var dto=service.create(input,auth);
        assertThat(dto.status()).isEqualTo(PackageStatus.PENDING);assertThat(dto.totalVolumeCm3()).isEqualByComparingTo("8000");
        assertThat(dto.items().getFirst().quantity()).isEqualTo(1);
        verify(repository,never()).findByTripIdAndStatus(any(),any());
    }
    private PackageItem item(String l,String w,String h,String kg,int q) { PackageItem i=new PackageItem();i.setLengthCm(new BigDecimal(l));i.setWidthCm(new BigDecimal(w));i.setHeightCm(new BigDecimal(h));i.setWeightKg(new BigDecimal(kg));i.setQuantity(q);return i; }
}
