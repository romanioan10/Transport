package org.transport.service;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.transport.model.User;
import org.transport.repository.UserRepository;
import org.transport.exception.NotFoundException;
/** Reads Operations' private contact projection; account changes belong to Identity. */
@Service @RequiredArgsConstructor
public class UserService {
    private final UserRepository users;
    public User getCurrentUserEntity(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new NotFoundException("Contact not found"));
    }
}
