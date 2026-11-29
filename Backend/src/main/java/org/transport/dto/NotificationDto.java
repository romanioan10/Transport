package org.transport.dto;
import org.transport.model.Notification;
import java.time.Instant;
import java.util.UUID;
public record NotificationDto(UUID id,String type,String title,String message,boolean read,Instant createdAt,String relatedEntityType,String relatedEntityId) {
    public static NotificationDto from(Notification n) { return new NotificationDto(n.getId(),n.getType(),n.getTitle(),n.getMessage(),n.isRead(),n.getCreatedAt(),n.getRelatedEntityType(),n.getRelatedEntityId()); }
}
