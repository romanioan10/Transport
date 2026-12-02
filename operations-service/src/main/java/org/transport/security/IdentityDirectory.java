package org.transport.security;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.transport.dto.UserDto;
/** Local contact projection. Only Identity owns account and credential writes. */
@Service @RequiredArgsConstructor
public class IdentityDirectory {
    private final JdbcTemplate jdbc;
    private final RestClient identityClient;
    @Value("${app.service-token}") private String serviceToken;
    private volatile long refreshedAt;
    public record Entry(UserDto user, boolean driverActive) {}
    @Transactional public synchronized void refresh(UserDto actor,boolean force) {
        boolean full=force || System.currentTimeMillis()-refreshedAt>10000;
        Entry[] entries = full ? identityClient.get().uri("/internal/directory")
                .header("X-Service-Token", serviceToken).retrieve().body(Entry[].class) : new Entry[]{new Entry(actor,true)};
        if (entries == null) throw new IllegalStateException("Empty identity directory response");
        for (Entry entry : entries) {
            UserDto u = entry.user();
            jdbc.update("""
                insert into users(id,email,first_name,last_name,phone_number,role,status,created_at,updated_at)
                values (?,?,?,?,?,?,?,?,now()) on conflict(id) do update set
                email=excluded.email, first_name=excluded.first_name,last_name=excluded.last_name,
                phone_number=excluded.phone_number,role=excluded.role,status=excluded.status,updated_at=now()
                """, u.id(),u.email(),u.firstName(),u.lastName(),u.phoneNumber(),u.role(),u.status().name(),
                    java.sql.Timestamp.from(u.createdAt() == null ? java.time.Instant.now() : u.createdAt()));
            if (full && u.role().equals("DRIVER")) jdbc.update("""
                insert into driver_profiles(id,user_id,active,created_at,updated_at) values (gen_random_uuid(),?,?,now(),now())
                on conflict(user_id) do update set active=excluded.active,updated_at=now()
                """,u.id(),entry.driverActive());
        }
        if(full) org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCommit(){refreshedAt=System.currentTimeMillis();}
            });
    }
}
