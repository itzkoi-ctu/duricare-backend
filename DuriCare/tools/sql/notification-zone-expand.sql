-- Explicit additive migration. Never put this file in automatic initialization resources.
-- Caller sets the reviewed application schema search_path and this session-only approval:
-- SET duricare.notification_zone_expansion='EXPLICITLY_APPROVED';
BEGIN;
DO $$ BEGIN
    IF current_setting('duricare.notification_zone_expansion', true) IS DISTINCT FROM 'EXPLICITLY_APPROVED' THEN
        RAISE EXCEPTION 'NF_EXPLICIT_EXPANSION_REQUIRED';
    END IF;
END $$;

CREATE TABLE notification_telegram_binding (
    app_user_id bigint PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    telegram_user_id bigint, private_chat_id bigint,
    status varchar(24) NOT NULL CHECK (status IN ('ACTIVE','UNLINKED','BLOCKED','RELINK_REQUIRED')),
    generation bigint NOT NULL DEFAULT 0 CHECK (generation >= 0),
    owner_auth_epoch bigint NOT NULL CHECK (owner_auth_epoch >= 0),
    linked_at timestamptz, updated_at timestamptz NOT NULL,
    CONSTRAINT nf_binding_identity CHECK (
        (status='UNLINKED' AND telegram_user_id IS NULL AND private_chat_id IS NULL) OR
        (status<>'UNLINKED' AND telegram_user_id IS NOT NULL AND private_chat_id IS NOT NULL
            AND telegram_user_id>0 AND private_chat_id=telegram_user_id))
);
CREATE UNIQUE INDEX nf_binding_chat ON notification_telegram_binding(private_chat_id) WHERE status<>'UNLINKED';
CREATE UNIQUE INDEX nf_binding_telegram ON notification_telegram_binding(telegram_user_id) WHERE status<>'UNLINKED';

CREATE TABLE notification_telegram_link_intent (
    id uuid PRIMARY KEY, app_user_id bigint NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_hash bytea NOT NULL UNIQUE CHECK (octet_length(token_hash)=32),
    status varchar(24) NOT NULL CHECK (status IN ('ISSUED','CANDIDATE','CONFIRMED','EXPIRED','REVOKED')),
    expected_binding_generation bigint NOT NULL CHECK (expected_binding_generation>=0),
    issuer_owner_epoch bigint NOT NULL CHECK (issuer_owner_epoch>=0),
    version bigint NOT NULL CHECK (version>=0), expires_at timestamptz NOT NULL, created_at timestamptz NOT NULL,
    candidate_telegram_id bigint, candidate_chat_id bigint, candidate_label varchar(120),
    CONSTRAINT nf_candidate_identity CHECK (
        (candidate_telegram_id IS NULL AND candidate_chat_id IS NULL) OR
        (candidate_telegram_id IS NOT NULL AND candidate_chat_id IS NOT NULL
            AND candidate_telegram_id>0 AND candidate_chat_id=candidate_telegram_id))
);
CREATE UNIQUE INDEX nf_one_pending_intent ON notification_telegram_link_intent(app_user_id)
    WHERE status IN ('ISSUED','CANDIDATE');
CREATE INDEX nf_intent_actor ON notification_telegram_link_intent(app_user_id,created_at);

CREATE TABLE notification_zone_subscription (
    app_user_id bigint NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    zone_id bigint NOT NULL REFERENCES zone(id) ON DELETE CASCADE,
    hard_enabled boolean NOT NULL DEFAULT false, agentic_enabled boolean NOT NULL DEFAULT false,
    hard_since timestamptz, agentic_since timestamptz,
    version bigint NOT NULL CHECK (version>0), updated_at timestamptz NOT NULL,
    PRIMARY KEY(app_user_id,zone_id),
    CONSTRAINT nf_subscription_since CHECK (
        hard_enabled=(hard_since IS NOT NULL) AND agentic_enabled=(agentic_since IS NOT NULL))
);
CREATE INDEX nf_subscription_zone ON notification_zone_subscription(zone_id,app_user_id);

CREATE TABLE notification_telegram_update (
    bot_alias varchar(32) NOT NULL, update_id bigint NOT NULL CHECK (update_id>=0),
    body_hash bytea NOT NULL CHECK (octet_length(body_hash)=32),
    processed_at timestamptz NOT NULL, outcome_code varchar(48) NOT NULL,
    PRIMARY KEY(bot_alias,update_id)
);

CREATE TABLE notification_delivery (
    id uuid PRIMARY KEY, alert_id bigint NOT NULL REFERENCES alert(id) ON DELETE CASCADE,
    zone_id bigint NOT NULL REFERENCES zone(id) ON DELETE CASCADE, source_farm_id bigint NOT NULL,
    destination_key varchar(48) NOT NULL, recipient_user_id bigint REFERENCES app_user(id) ON DELETE CASCADE,
    binding_generation bigint, kind varchar(12) NOT NULL CHECK (kind IN ('HARD','AGENTIC')),
    created_at timestamptz NOT NULL, not_before timestamptz NOT NULL, expires_at timestamptz NOT NULL,
    state varchar(16) NOT NULL CHECK (state IN ('PENDING','ATTEMPTING','SENT','SUPPRESSED','FAILED','UNKNOWN')),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 3),
    fence bigint NOT NULL DEFAULT 0 CHECK (fence>=0), lease_until timestamptz,
    telegram_message_id bigint, safe_error_code varchar(48),
    CONSTRAINT nf_destination CHECK (
        (recipient_user_id IS NOT NULL AND binding_generation IS NOT NULL
            AND binding_generation>=0 AND destination_key='USER:'||recipient_user_id) OR
        (recipient_user_id IS NULL AND binding_generation IS NULL AND destination_key='LEGACY_ADMIN')),
    CONSTRAINT nf_delivery_window CHECK (expires_at>created_at),
    CONSTRAINT nf_delivery_sent CHECK ((state='SENT')=(telegram_message_id IS NOT NULL)),
    CONSTRAINT nf_delivery_lease CHECK ((state='ATTEMPTING')=(lease_until IS NOT NULL)),
    CONSTRAINT nf_delivery_ack CHECK (telegram_message_id IS NULL OR telegram_message_id>0),
    UNIQUE(alert_id,destination_key)
);
CREATE INDEX nf_delivery_pending ON notification_delivery(not_before,id) WHERE state='PENDING';
CREATE INDEX nf_delivery_user ON notification_delivery(recipient_user_id,created_at);
COMMIT;
