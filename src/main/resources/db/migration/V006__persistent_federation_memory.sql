-- Milestone 006: persistent memory, versioned governance, and append-only audit.
-- PostgreSQL. Content is stored by reference; this schema does not store raw
-- conversational content or grant access to referenced objects.

CREATE TABLE memory_records (
    id UUID PRIMARY KEY,
    logical_key TEXT NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    category TEXT NOT NULL,
    title TEXT NOT NULL,
    content_reference TEXT NOT NULL,
    participant_owner UUID NULL,
    access_level TEXT NOT NULL,
    status TEXT NOT NULL,
    provenance_origin TEXT NOT NULL,
    provenance_author TEXT NOT NULL,
    provenance_created_at TIMESTAMPTZ NOT NULL,
    source_references JSONB NOT NULL DEFAULT '[]'::jsonb,
    content_sha256 CHAR(64) NOT NULL,
    retention_until TIMESTAMPTZ NULL,
    review_at TIMESTAMPTZ NULL,
    retention_rationale TEXT NOT NULL,
    legal_hold BOOLEAN NOT NULL DEFAULT FALSE,
    supersedes_id UUID NULL REFERENCES memory_records(id),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_memory_logical_version UNIQUE (logical_key, version),
    CONSTRAINT ck_memory_sha256 CHECK (content_sha256 ~ '^[0-9a-fA-F]{64}$')
);

CREATE INDEX ix_memory_records_key_version
    ON memory_records (logical_key, version DESC);
CREATE INDEX ix_memory_records_access_status
    ON memory_records (access_level, status, category);

CREATE TABLE governance_documents (
    id UUID PRIMARY KEY,
    document_key TEXT NOT NULL,
    version TEXT NOT NULL,
    title TEXT NOT NULL,
    content_reference TEXT NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    status TEXT NOT NULL,
    adopted_by TEXT NULL,
    adopted_at TIMESTAMPTZ NULL,
    supersedes_id UUID NULL REFERENCES governance_documents(id),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_governance_document_version UNIQUE (document_key, version),
    CONSTRAINT ck_governance_sha256 CHECK (content_sha256 ~ '^[0-9a-fA-F]{64}$')
);

CREATE INDEX ix_governance_documents_status
    ON governance_documents (document_key, status);

CREATE TABLE federation_audit_events (
    sequence BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id UUID NOT NULL UNIQUE,
    occurred_at TIMESTAMPTZ NOT NULL,
    actor TEXT NOT NULL,
    action TEXT NOT NULL,
    aggregate_type TEXT NOT NULL,
    aggregate_id TEXT NOT NULL,
    payload_reference TEXT NOT NULL,
    previous_hash CHAR(64) NOT NULL,
    event_hash CHAR(64) NOT NULL,
    CONSTRAINT ck_audit_previous_hash CHECK (previous_hash ~ '^[0-9a-fA-F]{64}$'),
    CONSTRAINT ck_audit_event_hash CHECK (event_hash ~ '^[0-9a-fA-F]{64}$')
);

-- Prevent ordinary UPDATE/DELETE at the database layer. A privileged
-- migration/retention process must be separately governed and audited.
CREATE FUNCTION reject_audit_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'federation_audit_events is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_no_update
    BEFORE UPDATE OR DELETE ON federation_audit_events
    FOR EACH ROW EXECUTE FUNCTION reject_audit_mutation();
