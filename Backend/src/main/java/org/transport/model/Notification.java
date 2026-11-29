package org.transport.model;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
@Entity @Table(name="notifications", indexes=@Index(name="ix_notifications_recipient",columnList="recipient_id")) @Getter @Setter
public class Notification extends UuidEntity {
    @ManyToOne(fetch=FetchType.LAZY,optional=false) private User recipient;
    @Column(nullable=false) private String type;
    @Column(nullable=false) private String title;
    @Column(nullable=false,length=2000) private String message;
    @Column(nullable=false) private boolean read;
    private String relatedEntityType;
    private String relatedEntityId;
}
