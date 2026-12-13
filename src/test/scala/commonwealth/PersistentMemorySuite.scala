package commonwealth

import commonwealth.domain.ParticipantId
import commonwealth.memory.*
import java.time.Instant
import java.util.UUID
import munit.FunSuite

final class PersistentMemorySuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val participant = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000001"))

  private def record(
      version: Int = 1,
      supersedes: Option[MemoryRecordId] = None
  ): MemoryRecord =
    MemoryRecord(
      MemoryIds.memoryRecord(),
      "project:commonwealth",
      version,
      MemoryCategory.Project,
      "Federated Commonwealth",
      "object://memory/project-commonwealth",
      Some(participant),
      AccessLevel.Participants,
      RecordStatus.Active,
      Provenance("conversation", "farhan", now, Vector("chat://source/1"), "a" * 64),
      RetentionPolicy(None, None, "Retain while project is active", false),
      supersedes,
      now
    )

  test("accepts a well-formed first memory version"):
    assert(PersistentMemory.validateNextVersion(None, record()).isRight)

  test("requires the first version to be one"):
    assert(PersistentMemory.validateNextVersion(None, record(version = 2)).isLeft)

  test("requires sequential versioning and explicit supersession"):
    val previous = record()
    val skipped = record(version = 3, supersedes = Some(previous.id))
    assert(PersistentMemory.validateNextVersion(Some(previous), skipped).isLeft)
    val missingLink = record(version = 2)
    assert(PersistentMemory.validateNextVersion(Some(previous), missingLink).isLeft)

  test("rejects malformed content digest"):
    val invalid = record().copy(provenance = record().provenance.copy(contentSha256 = "bad"))
    assert(PersistentMemory.validate(invalid).isLeft)

  test("legal hold prevents deletion"):
    val held = record().copy(retention = RetentionPolicy(None, None, "Legal hold", true))
    assert(PersistentMemory.validateRetentionDeletion(held, now).isLeft)

  test("unexpired retention prevents deletion"):
    val retained = record().copy(retention =
      RetentionPolicy(Some(now.plusSeconds(3600)), None, "Project retention", false))
    assert(PersistentMemory.validateRetentionDeletion(retained, now).isLeft)

  test("governance document cannot jump directly from draft to accepted"):
    assert(PersistentMemory.validateGovernanceTransition(
      GovernanceDocumentStatus.Draft,
      GovernanceDocumentStatus.Accepted
    ).isLeft)

  test("governance document follows explicit proposal and acceptance"):
    assert(PersistentMemory.validateGovernanceTransition(
      GovernanceDocumentStatus.Draft,
      GovernanceDocumentStatus.Proposed
    ).isRight)
    assert(PersistentMemory.validateGovernanceTransition(
      GovernanceDocumentStatus.Proposed,
      GovernanceDocumentStatus.Accepted
    ).isRight)

  test("audit chain verifies an ordered append-only sequence"):
    val first = AuditChain.append(
      NewAuditEvent(now, "farhan", "MEMORY_CREATED", "MemoryRecord", "m-1", "object://event/1"),
      None
    )
    val second = AuditChain.append(
      NewAuditEvent(now.plusSeconds(1), "sora", "MEMORY_VERSIONED", "MemoryRecord", "m-1", "object://event/2"),
      Some(first)
    )
    assert(AuditChain.verify(Vector(first, second)).isRight)

  test("audit chain detects tampering"):
    val first = AuditChain.append(
      NewAuditEvent(now, "farhan", "MEMORY_CREATED", "MemoryRecord", "m-1", "object://event/1"),
      None
    )
    val tampered = first.copy(action = "ALTERED")
    assert(AuditChain.verify(Vector(tampered)).isLeft)
