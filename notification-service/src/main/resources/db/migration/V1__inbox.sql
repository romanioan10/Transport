CREATE TABLE inbox (
    sequence bigserial UNIQUE NOT NULL,
    id uuid PRIMARY KEY,
    recipient_id bigint NOT NULL,
    type varchar(255) NOT NULL,
    title varchar(255) NOT NULL,
    message varchar(2000) NOT NULL,
    is_read boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL,
    related_entity_type varchar(255),
    related_entity_id varchar(255)
);
CREATE INDEX ix_inbox_recipient_sequence ON inbox(recipient_id, sequence);
