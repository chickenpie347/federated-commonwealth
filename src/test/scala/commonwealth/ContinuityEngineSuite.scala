package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.continuity.*

final class ContinuityEngineSuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val predecessorId = ParticipantId(UUID.randomUUID())
  private val successorId = ParticipantId(UUID.randomUUID())

  private def participant(
      id: ParticipantId,
      name: String,
      status: ParticipantStatus
  ) =
    Participant(
      id, name, "Provider", Some("model-x"), Some("config-1"),
      status, Vector.empty, Set("research"), Vector.empty,
      Vector("provider-policy"), now,
      if status == ParticipantStatus.Active then Some(now) else None
    )

  private val predecessor =
    participant(predecessorId, "Sora-old", ParticipantStatus.Retired)
  private val successor =
    participant(successorId, "Sora-successor", ParticipantStatus.Active)

  private val payload = "accepted governance record version 2"
  private val record = TransferableRecord(
    "records/governance-v2",
    RecordCategory.GovernanceRecord,
    ContinuityEngine.sha256(payload)
  )

  private val responsibilities = Vector(
    ResponsibilityTransfer(
      "project/review-open-items",
      "Review unresolved project items",
      "Project alpha only"
    )
  )

  private val exclusions = ContinuityEngine.MandatoryExcludedClaims

  private def proposed =
    ContinuityEngine.propose(
      predecessor, successor, Vector(record), responsibilities,
      exclusions, now
    ).toOption.get

  test("proposes a handover between distinct participants"):
    val result = proposed
    assertEquals(result.status, HandoverStatus.Proposed)
    assertEquals(result.predecessorId, predecessorId)
    assertEquals(result.successorId, successorId)

  test("rejects same participant as predecessor and successor"):
    assertEquals(
      ContinuityEngine.propose(
        predecessor, predecessor, Vector(record), responsibilities,
        exclusions, now
      ),
      Left(HandoverError.SameParticipant)
    )

  test("requires an active successor"):
    val inactive = participant(successorId, "Successor", ParticipantStatus.Suspended)
    assertEquals(
      ContinuityEngine.propose(
        predecessor, inactive, Vector(record), responsibilities,
        exclusions, now
      ),
      Left(HandoverError.SuccessorNotActive)
    )

  test("requires explicit exclusions for unsupported continuity claims"):
    assertEquals(
      ContinuityEngine.propose(
        predecessor, successor, Vector(record), responsibilities,
        Vector("Some generic note"), now
      ),
      Left(HandoverError.MissingExcludedClaims)
    )

  test("rejects transfer of authority or permissions"):
    val unsafe = Vector(
      ResponsibilityTransfer(
        "authority/admin",
        "Transfer authority and permissions",
        "Entire federation"
      )
    )
    assertEquals(
      ContinuityEngine.propose(
        predecessor, successor, Vector(record), unsafe, exclusions, now
      ),
      Left(HandoverError.AuthorityCannotBeTransferred)
    )

  test("verifies record integrity against source hashes"):
    val verified = ContinuityEngine.verifyIntegrity(
      proposed, Map(record.reference -> record.sha256), now
    ).toOption.get
    assertEquals(verified.status, HandoverStatus.Verified)
    assertEquals(verified.verifiedAt, Some(now))

  test("rejects a record whose hash does not match"):
    assertEquals(
      ContinuityEngine.verifyIntegrity(
        proposed, Map(record.reference -> "incorrect-hash"), now
      ),
      Left(HandoverError.IntegrityMismatch(record.reference))
    )

  test("approval requires verified handover and human approval reference"):
    assertEquals(
      ContinuityEngine.approve(proposed, Some(HandoverApproval("Farhan", "approval-1", now))),
      Left(HandoverError.NotVerified)
    )
    val verified = ContinuityEngine.verifyIntegrity(
      proposed, Map(record.reference -> record.sha256), now
    ).toOption.get
    assertEquals(
      ContinuityEngine.approve(verified, Some(HandoverApproval("Farhan", "", now))),
      Left(HandoverError.ApprovalReferenceMissing)
    )

  test("approved handover preserves records but does not transfer authority"):
    val verified = ContinuityEngine.verifyIntegrity(
      proposed, Map(record.reference -> record.sha256), now
    ).toOption.get
    val approved = ContinuityEngine.approve(
      verified, Some(HandoverApproval("Farhan", "approval-001", now))
    ).toOption.get
    assertEquals(approved.status, HandoverStatus.Approved)
    assertEquals(approved.records, Vector(record))
    assertEquals(approved.responsibilities, responsibilities)
    assertEquals(approved.approval.map(_.approvalReference), Some("approval-001"))
