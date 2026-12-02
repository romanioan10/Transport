package org.transport.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** Client role membership, separate from the shared account identity. */
@Entity
@Table(name="client_profiles")
@Getter
@Setter
public class ClientProfile extends UuidEntity {
    @OneToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(nullable=false,unique=true)
    private User user;
}
