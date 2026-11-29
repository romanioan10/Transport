package org.transport.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.transport.model.Notification;
import java.util.*;
public interface NotificationRepository extends JpaRepository<Notification,UUID> {
    List<Notification> findByRecipientIdOrderByCreatedAtDesc(Long id);
    Optional<Notification> findByIdAndRecipientId(UUID id,Long recipientId);
}
