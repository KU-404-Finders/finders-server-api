CREATE TABLE notification_events (
    id uuid PRIMARY KEY,
    event_key varchar(160) NOT NULL UNIQUE,
    kind varchar(24) NOT NULL CHECK (kind IN ('CHAT')),
    source_id bigint NOT NULL,
    room_id bigint NOT NULL,
    sender_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    recipient_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title varchar(200) NOT NULL,
    body varchar(2000) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','PROCESSING','RETRY','DONE','CANCELLED','FAILED')),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    lease_token uuid,
    lease_until timestamptz,
    error_code varchar(80),
    CHECK (sender_id <> recipient_id),
    CHECK ((lease_token IS NULL) = (lease_until IS NULL))
);
CREATE INDEX notification_events_pending ON notification_events(next_attempt_at, created_at, id)
    WHERE status IN ('PENDING','RETRY','PROCESSING');
CREATE INDEX notification_events_sender ON notification_events(sender_id);
CREATE INDEX notification_events_recipient ON notification_events(recipient_id);

-- Phase 1: one inbox row per source event. Grouping/read/settings APIs follow in later phases.
CREATE TABLE notifications (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL UNIQUE REFERENCES notification_events(id) ON DELETE CASCADE,
    recipient_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind varchar(24) NOT NULL CHECK (kind IN ('CHAT')),
    room_id bigint NOT NULL,
    message_id bigint NOT NULL,
    title varchar(200) NOT NULL,
    body varchar(2000) NOT NULL,
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    read_at timestamptz
);
CREATE INDEX notifications_recipient_created ON notifications(recipient_id, created_at DESC, id);

-- Immutable device/payload snapshot. No FK to push_devices: old failures need their own audit state.
CREATE TABLE notification_deliveries (
    id uuid PRIMARY KEY,
    notification_id uuid NOT NULL REFERENCES notifications(id) ON DELETE CASCADE,
    device_id bigint NOT NULL,
    installation_id varchar(255) NOT NULL,
    platform varchar(20) NOT NULL CHECK (platform IN ('ANDROID','IOS')),
    registered_at timestamp NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','PROCESSING','RETRY','SENT','UNREGISTERED','REJECTED','CANCELLED','FAILED')),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    lease_token uuid,
    lease_until timestamptz,
    error_code varchar(80),
    UNIQUE(notification_id, device_id),
    CHECK ((lease_token IS NULL) = (lease_until IS NULL))
);
CREATE INDEX notification_deliveries_pending ON notification_deliveries(next_attempt_at, created_at, id)
    WHERE status IN ('PENDING','RETRY','PROCESSING');
