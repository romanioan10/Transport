package org.transport.service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.transport.dto.TrailerDto;
import org.transport.dto.requests.TrailerRequest;
import org.transport.model.Trailer;
import org.transport.repository.*;
import org.transport.exception.*;
import java.util.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class TrailerService {
    private final TrailerRepository trailers;
    private final TripRepository trips;
    public List<TrailerDto> list() { return trailers.findAll().stream().map(TrailerDto::from).toList(); }
    @Transactional public TrailerDto save(UUID id, TrailerRequest r) {
        Trailer t = id == null ? new Trailer() : trailers.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Trailer not found"));
        t.setRegistrationNumber(r.registrationNumber().trim()); t.setVolumeCapacityCm3(r.volumeCapacityCm3());
        t.setWeightCapacityKg(r.weightCapacityKg()); t.setStatus(r.status());
        return TrailerDto.from(trailers.saveAndFlush(t));
    }
    @Transactional public void delete(UUID id) {
        Trailer t = trailers.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Trailer not found"));
        if (trips.existsByTrailerId(id)) throw new ConflictException("Trailer has trip history; deactivate it instead");
        trailers.delete(t);
    }
}
