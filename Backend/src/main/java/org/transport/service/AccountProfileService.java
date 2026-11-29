package org.transport.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.transport.model.*;
import org.transport.repository.*;

@Service
@RequiredArgsConstructor
public class AccountProfileService {
    private final UserRepository users;
    private final DriverProfileRepository drivers;
    private final ClientProfileRepository clients;

    @Transactional
    public void ensure(User user) {
        // Serialize first-login backfill and role changes for legacy accounts.
        users.findForUpdateById(user.getId()).orElseThrow();
        if(user.getRole()==UserRole.DRIVER && drivers.findByUserId(user.getId()).isEmpty()) {
            DriverProfile profile=new DriverProfile();
            profile.setUser(user);
            drivers.save(profile);
        }
        if(user.getRole()==UserRole.CLIENT && clients.findByUserId(user.getId()).isEmpty()) {
            ClientProfile profile=new ClientProfile();
            profile.setUser(user);
            clients.save(profile);
        }
    }
}
