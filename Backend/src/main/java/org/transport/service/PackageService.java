package org.transport.service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;
import org.transport.dto.*;
import org.transport.dto.requests.*;
import org.transport.model.*;
import org.transport.repository.*;
import org.transport.exception.*;
import java.math.BigDecimal;
import java.util.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class PackageService {
    private final PackageRequestRepository packages;
    private final TripRepository trips;
    private final UserService users;
    private final TripService tripService;
    private final NotificationService notifications;
    private final jakarta.persistence.EntityManager entityManager;
    @Transactional public PackageDto create(CreatePackageRequest r,Authentication auth) {
        User client=users.getCurrentUserEntity(auth);
        if(client.getRole()!=UserRole.CLIENT || client.getStatus()!=UserStatus.ACTIVE) throw new AccessDeniedException("Only active clients may submit packages");
        Trip trip=lock(r.tripId());
        if(!tripService.isAvailable(trip)) throw new BadRequestException("Trip is not open for package requests");
        PackageRequest p=new PackageRequest(); p.setTrip(trip); p.setClient(client); p.setPickup(r.pickup().toLocation()); p.setDelivery(r.delivery().toLocation()); p.setNotes(r.notes());
        for(var input:r.items()) {
            PackageItem i=new PackageItem(); i.setRequest(p); i.setLengthCm(input.lengthCm()); i.setWidthCm(input.widthCm()); i.setHeightCm(input.heightCm()); i.setWeightKg(input.weightKg()); i.setQuantity(input.quantity()==null?1:input.quantity()); i.setDescription(input.description());
            if(i.getLengthCm().signum()<=0 || i.getWidthCm().signum()<=0 || i.getHeightCm().signum()<=0 || i.getWeightKg().signum()<=0 || i.getQuantity()<=0) throw new BadRequestException("Package dimensions, weight and quantity must be positive");
            p.getItems().add(i);
        }
        if(p.getItems().isEmpty()) throw new BadRequestException("At least one package item is required");
        packages.saveAndFlush(p); notifications.admins("PACKAGE_CREATED","A package request is awaiting review",trip.getId());
        return PackageDto.from(p);
    }
    public List<PackageDto> list(Authentication auth) {
        User actor=users.getCurrentUserEntity(auth);
        if(actor.getRole()==UserRole.CLIENT) return packages.findByClientIdOrderByCreatedAtDesc(actor.getId()).stream().map(PackageDto::from).toList();
        if(actor.getRole()!=UserRole.ADMIN) throw new AccessDeniedException("Use the assigned trip manifest");
        return packages.findAllByOrderByCreatedAtDesc().stream().map(PackageDto::from).toList();
    }
    public List<PackageDto> forTrip(UUID id,Authentication auth) {
        Trip t=trips.findById(id).orElseThrow(() -> new NotFoundException("Trip not found")); tripService.requireOperationalAccess(t,users.getCurrentUserEntity(auth));
        return packages.findByTripIdOrderByCreatedAtDesc(id).stream().map(PackageDto::from).toList();
    }
    @Transactional public PackageDto status(UUID id,PackageStatus target,Authentication auth) {
        PackageRequest p=find(id); lock(p.getTrip().getId());
        // Reload after obtaining the trip lock to see a competing decision.
        entityManager.refresh(p);
        User actor=users.getCurrentUserEntity(auth);
        if(actor.getRole()!=UserRole.ADMIN && !(actor.getRole()==UserRole.CLIENT && p.getClient().getId().equals(actor.getId()) && p.getStatus()==PackageStatus.PENDING && target==PackageStatus.CANCELLED)) throw new AccessDeniedException("Only administrators may review or cancel approved packages");
        if(p.getStatus()==target) return PackageDto.from(p);
        if(!((p.getStatus()==PackageStatus.PENDING && Set.of(PackageStatus.APPROVED,PackageStatus.REJECTED,PackageStatus.CANCELLED).contains(target)) || (p.getStatus()==PackageStatus.APPROVED && target==PackageStatus.CANCELLED))) throw new BadRequestException("Invalid package status transition");
        if(p.getTrip().getStatus()==TripStatus.COMPLETED) throw new BadRequestException("Completed trip history cannot change");
        if(target==PackageStatus.APPROVED) {
            if(!tripService.isAvailable(p.getTrip())) throw new BadRequestException("Approval requires an available trip");
            var approved=packages.findByTripIdAndStatus(p.getTrip().getId(),PackageStatus.APPROVED);
            BigDecimal volume=approved.stream().map(PackageRequest::volume).reduce(p.volume(),BigDecimal::add);
            BigDecimal weight=approved.stream().map(PackageRequest::weight).reduce(p.weight(),BigDecimal::add);
            if(p.getTrip().getCargoVolumeCapacity()==null || p.getTrip().getCargoWeightCapacity()==null || volume.compareTo(BigDecimal.valueOf(p.getTrip().getCargoVolumeCapacity()))>0 || weight.compareTo(BigDecimal.valueOf(p.getTrip().getCargoWeightCapacity()))>0) throw new ConflictException("Insufficient cargo volume or weight capacity");
        }
        p.setStatus(target); packages.flush(); notifications.send(p.getClient(),"PACKAGE_"+target,"Your package request is "+target.name().toLowerCase(),p.getTrip().getId());
        notifications.send(p.getTrip().getDriver(),"PACKAGE_"+target,"A trip package request is "+target.name().toLowerCase(),p.getTrip().getId());
        return PackageDto.from(p);
    }
    @Transactional public PackageDto payment(UUID id,BookingPaymentRequest r) { PackageRequest p=find(id); lock(p.getTrip().getId()); entityManager.refresh(p); p.setPriceAmount(r.priceAmount()); p.setCurrency(r.currency()); p.setPaymentStatus(r.paymentStatus()); return PackageDto.from(p); }
    private PackageRequest find(UUID id) { return packages.findById(id).orElseThrow(() -> new NotFoundException("Package request not found")); }
    private Trip lock(UUID id) { return trips.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Trip not found")); }
}
