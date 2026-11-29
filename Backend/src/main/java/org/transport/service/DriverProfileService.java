package org.transport.service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.transport.model.*;
import org.transport.repository.*;
import org.transport.exception.*;
import java.util.List;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class DriverProfileService {
    private final UserRepository users;
    private final DriverProfileRepository profiles;
    private final PasswordEncoder encoder;
    public record Profile(Long userId,boolean active) {}
    public List<Profile> list() { return users.findByRole(UserRole.DRIVER).stream().map(u -> new Profile(u.getId(),profiles.findByUserId(u.getId()).map(DriverProfile::isActive).orElse(true))).toList(); }
    @Transactional public Profile update(Long id,boolean active,String password) {
        User user=users.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Driver not found"));
        if(user.getRole()!=UserRole.DRIVER) throw new BadRequestException("User is not a driver");
        DriverProfile p=profiles.findByUserId(id).orElseGet(() -> { DriverProfile n=new DriverProfile(); n.setUser(user); return n; });
        p.setActive(active); profiles.save(p);
        if(password!=null && !password.isBlank()) {
            if(password.length()<12 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72) throw new BadRequestException("Temporary password must be at least 12 characters and at most 72 UTF-8 bytes");
            user.setPassword(encoder.encode(password));
        }
        return new Profile(id,active);
    }
}
