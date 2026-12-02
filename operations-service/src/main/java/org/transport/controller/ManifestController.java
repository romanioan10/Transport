package org.transport.controller;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.transport.service.*;
import org.transport.exception.NotFoundException;
import tools.jackson.databind.json.JsonMapper;

@RestController @RequiredArgsConstructor
public class ManifestController {
    private final TripService trips;
    private final BookingService bookings;
    private final PackageService packages;
    private final UserService users;
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    @PostMapping("/trips/{id}/manifest") @PreAuthorize("hasAnyRole('ADMIN','DRIVER')")
    @ResponseStatus(HttpStatus.ACCEPTED) @Transactional
    public Map<String,Object> request(@PathVariable UUID id,Authentication auth) {
        var trip=trips.get(id,auth); // Checks assigned driver ownership.
        var seats=bookings.forTrip(id,auth);
        var cargo=packages.forTrip(id,auth);
        UUID job=UUID.randomUUID();
        String payload=json.writeValueAsString(Map.of("jobId",job,"trip",trip,"bookings",seats,"packages",cargo));
        jdbc.update("insert into manifest_jobs(id,trip_id,requested_by,payload) values (?,?,?,?)",job,id,users.getCurrentUserEntity(auth).getId(),payload);
        return Map.of("id",job,"status","PENDING");
    }
    @GetMapping("/reports/{id}") @PreAuthorize("hasAnyRole('ADMIN','DRIVER')")
    public Map<String,Object> result(@PathVariable UUID id,Authentication auth) {
        var rows=jdbc.queryForList("select id,trip_id,status,result from manifest_jobs where id=?",id);
        if(rows.isEmpty()) throw new NotFoundException("Report not found");
        var row=rows.getFirst(); trips.get((UUID)row.get("trip_id"),auth);
        Map<String,Object> response=new LinkedHashMap<>();response.put("id",id);response.put("status",row.get("status"));
        if(row.get("result")!=null) response.put("result",json.readTree(row.get("result").toString()));
        return response;
    }
}
