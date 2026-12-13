# Federated Intelligence Commonwealth

Scala 3 prototype for a human-governed, federated collaboration architecture.

## Current scope (v0.2)

- Typed domain entities and identifiers.
- Participant, council, task, submission, dissent, decision and handover models.
- Pure authority policy with scoped grants and expiry.
- Explicit task state transitions.
- Validated participant proposal and admission requiring human approval and compatibility evidence.
- Working roles kept distinct from participant identities.
- Council creation, mandatory capability matching, membership changes and candidate ranking.
- Immutable in-memory federation state and ordered domain-event records.
- Unit tests for authority, task transitions, admission, capability matching and federation state changes.

## Design boundaries

- Working roles are distinct from participant identities.
- The domain layer has no HTTP, database or provider SDK dependencies.
- Governance rules are executable policy only after explicit configuration and approval.
- Provider rules remain independently applicable and cannot be overridden by this project.
- This prototype does not yet connect to AI providers or execute external actions.

## Requirements

- JDK 17 or newer
- sbt 1.10.7

## Run

```bash
sbt test
```

## Current limitations

- The federation state and event log are in-memory only.
- Event sequence numbers provide ordering, not cryptographic tamper evidence.
- Human approval and compatibility assessments are domain evidence objects; authenticated identity verification is not yet integrated.
- Capability declarations are not independently verified or benchmarked.
- No AI provider adapters or external actions are connected.

## Next increments

1. Independent submission isolation and minority-report lifecycle.
2. Repository interfaces and PostgreSQL persistence.
3. Flyway migrations and cryptographically chained append-only audit events.
4. http4s API, authentication and scoped service identities.
5. Provider adapters after the domain contracts stabilize.

## Milestone 003 — Independent Collaboration Engine

The workflow module now includes an immutable collaboration engine for independent
first-pass submissions, controlled disclosure, cross-review, minority reports and
synthesis.

- Each assigned active participant submits one independent first-pass response.
- During collection, the visibility function returns only the requester's own work.
- The first-pass phase cannot close until every assigned participant submits.
- After closure, submissions become visible for cross-review.
- Self-review and duplicate review are rejected.
- Every assigned reviewer must review every other participant's submission before synthesis.
- Minority reports are retained and linked to the proposed decision.

This is an in-memory domain implementation. Production confidentiality requires
repository-level access control and authenticated participant identity; the pure
visibility function alone is not a security boundary.

## Milestone 004 — Conflict Resolution and Containment

The `commonwealth.conflict` module provides a pure conflict lifecycle:

- Open a conflict with at least two participants and preserve competing positions.
- Classify it as factual, interpretive, policy, provider-constraint, value or authority.
- Gather evidence from participants registered in that conflict.
- Resolve with an explicit rationale and recorded evidence.
- Contain unresolved disagreement to a specified activity or scope.
- Reopen a contained conflict when new evidence is introduced.

Containment does not suspend or remove participants. A resolution is a recorded
outcome, not automatic authority to execute a consequential project change.

Reconsideration and evidence verification are prototype-level. Production must
verify evidence provenance and types independently rather than treating a
participant's description as proof.


## Milestone 005 — Continuity and Succession

The `commonwealth.continuity` module models explicit handover between distinct
participant configurations.

- A handover names a predecessor and an active successor.
- Records are explicitly enumerated with category and SHA-256 digest.
- The source-of-truth hashes must match before verification succeeds.
- Responsibilities are scoped and listed individually.
- Authority and permissions cannot be transferred as responsibilities.
- Mandatory exclusions prevent unsupported claims about model identity,
  subjective experience, consciousness, personal memory and inherited authority.
- A human approval reference is required after integrity verification.

The handover engine does not copy records or grant permissions. It records a
verified and approved transfer plan. Actual record transfer, access control,
revocation of predecessor credentials and provider-specific migration require
separate infrastructure adapters and human-authorised operations.

### Security note

SHA-256 here checks content integrity, not authenticity, authorship or truth.
Production must obtain hashes from trusted storage, authenticate approvers,
and protect audit records against modification.


## Milestone 006 — Persistent Federation Memory

Added a persistence-ready memory domain and PostgreSQL schema:

- Versioned memory records with stable logical keys and explicit supersession.
- Distinct categories for identity, project, task, decision, research,
  preference and operational memory.
- Explicit access levels, provenance metadata, content digests and retention
  policies, including legal-hold protection.
- Versioned governance documents with an explicit Draft → Proposed →
  Accepted lifecycle; accepted records are not silently overwritten.
- Append-only audit events with a SHA-256 hash chain.
- Repository ports for memory, governance documents and audit events.
- Flyway migration `V006__persistent_federation_memory.sql`.
- MUnit coverage for versioning, retention, governance transitions and
  audit-chain tampering.

The domain stores references to content rather than embedding private
conversation text in the database. Repository implementations must enforce
access control at query time and use transactions for version creation and
audit sequencing. The SQL trigger blocks ordinary audit updates/deletes;
database owners can still bypass controls, so production needs restricted
roles, backups and external tamper-evident checkpoints.

### Milestone 006 limitations

- Repository interfaces are ports only; no PostgreSQL/Doobie adapter is
  implemented yet.
- The migration has not been applied to a live database.
- Content-addressed storage and digest verification against retrieved bytes
  are not yet connected.
- The in-memory audit-chain verifier is a domain check, not a distributed
  consensus or external notarization mechanism.
- Access levels are policy labels; authenticated authorization enforcement
  remains a later milestone.
- No existing accepted governance files or participant records are imported
  automatically.
