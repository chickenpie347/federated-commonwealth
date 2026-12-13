package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.conflict.*

final class ConflictResolutionEngineSuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val task = TaskId(UUID.randomUUID())
  private val p1 = ParticipantId(UUID.randomUUID())
  private val p2 = ParticipantId(UUID.randomUUID())
  private val outsider = ParticipantId(UUID.randomUUID())

  private def opened =
    ConflictResolutionEngine.open(
      task,
      "Disagreement about whether a project claim is sufficiently supported",
      Set(p1, p2),
      Vector(
        ConflictPosition(p1, "The claim is adequately supported", Vector("Claim A"), now),
        ConflictPosition(p2, "The evidence is insufficient", Vector("Claim A"), now)
      ),
      now
    ).toOption.get

  private def classified =
    ConflictResolutionEngine.classify(opened, ConflictType.Factual, now).toOption.get

  private def evidence(participant: ParticipantId) =
    ConflictEvidence(
      UUID.randomUUID(), participant, "Independent source review",
      Vector(SourceReference("https://example.invalid/source", Some("Test source"), Some(now))), now
    )

  test("opens and classifies conflict while preserving both positions"):
    val result = classified
    assertEquals(result.status, ConflictStatus.EvidenceGathering)
    assertEquals(result.positions.size, 2)
    assertEquals(result.conflictType, Some(ConflictType.Factual))

  test("rejects conflicts with fewer than two participants"):
    assertEquals(
      ConflictResolutionEngine.open(task, "Conflict", Set(p1), Vector.empty, now),
      Left(ConflictError.InvalidParticipants)
    )

  test("rejects evidence from a participant outside the conflict"):
    assertEquals(
      ConflictResolutionEngine.submitEvidence(classified, evidence(outsider), now),
      Left(ConflictError.EvidenceFromUnauthorisedParticipant)
    )

  test("requires evidence and rationale before resolution"):
    assertEquals(
      ConflictResolutionEngine.resolve(classified, "Resolved", now),
      Left(ConflictError.NoEvidence)
    )

  test("resolves with recorded evidence and rationale"):
    val withEvidence = ConflictResolutionEngine.submitEvidence(classified, evidence(p1), now).toOption.get
    val resolved = ConflictResolutionEngine.resolve(withEvidence, "Source comparison supports position A", now).toOption.get
    assertEquals(resolved.status, ConflictStatus.Resolved)
    assertEquals(resolved.evidence.size, 1)
    assertEquals(resolved.resolution, Some("Source comparison supports position A"))

  test("contains unresolved conflict without removing participants"):
    val condition = ReconsiderationCondition("Reopen when new independent evidence arrives", Set("independent-source"), Set.empty)
    val contained = ConflictResolutionEngine.contain(
      classified, "Pause only the disputed claim in project X", condition, now
    ).toOption.get
    assertEquals(contained.status, ConflictStatus.Contained)
    assertEquals(contained.participants, Set(p1, p2))
    assertEquals(contained.containmentScope, Some("Pause only the disputed claim in project X"))

  test("reopens a contained conflict when new evidence arrives"):
    val condition = ReconsiderationCondition("New independent source", Set("independent-source"), Set.empty)
    val contained = ConflictResolutionEngine.contain(classified, "Project X claim only", condition, now).toOption.get
    val newEvidence = evidence(p2)
    val reopened = ConflictResolutionEngine.reopenWithNewEvidence(contained, newEvidence, now).toOption.get
    assertEquals(reopened.status, ConflictStatus.Reopened)
    assertEquals(reopened.evidence.map(_.id), Vector(newEvidence.id))

  test("does not reopen without new evidence"):
    val condition = ReconsiderationCondition("New independent source", Set("independent-source"), Set.empty)
    val contained = ConflictResolutionEngine.contain(classified, "Project X claim only", condition, now).toOption.get
    assertEquals(
      ConflictResolutionEngine.reopenWithNewEvidence(contained, evidence(outsider), now),
      Left(ConflictError.EvidenceFromUnauthorisedParticipant)
    )

  test("does not allow a second resolution"):
    val withEvidence = ConflictResolutionEngine.submitEvidence(classified, evidence(p1), now).toOption.get
    val resolved = ConflictResolutionEngine.resolve(withEvidence, "Resolved with rationale", now).toOption.get
    assertEquals(
      ConflictResolutionEngine.resolve(resolved, "Another resolution", now),
      Left(ConflictError.AlreadyResolved)
    )
