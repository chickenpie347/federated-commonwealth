package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.federation.*

final class CouncilRegistrySuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val participantId = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000020"))
  private val councilId = CouncilId(UUID.fromString("00000000-0000-0000-0000-000000000021"))

  private val participant = Participant(
    participantId, "Alex", "OpenAI", None, None,
    ParticipantStatus.Active, Vector("engineering"),
    Set("scala", "architecture"), Vector.empty,
    Vector("provider-policy"), now, Some(now)
  )

  private val council = Council(
    councilId, "Engineering", "Technical design and implementation",
    Set("scala", "architecture"), Set.empty, active = true, now
  )

  test("council membership requires an active participant with all mandatory capabilities"):
    val added = CouncilRegistry.addMember(council, participant).toOption.get
    assert(added.participantIds.contains(participantId))

  test("council rejects a participant missing a mandatory capability"):
    val incomplete = participant.copy(capabilities = Set("scala"))
    assertEquals(
      CouncilRegistry.addMember(council, incomplete),
      Left(CouncilError.CapabilityMismatch)
    )

  test("inactive participants cannot join councils"):
    val suspended = participant.copy(status = ParticipantStatus.Suspended)
    assertEquals(
      CouncilRegistry.addMember(council, suspended),
      Left(CouncilError.ParticipantNotActive)
    )

  test("capability matching ranks partial matches without granting membership"):
    val partial = participant.copy(capabilities = Set("scala"))
    val matches = CouncilRegistry.eligibleParticipants(council, Vector(partial, participant))
    assertEquals(matches.head.score, 1.0)
    assertEquals(matches(1).score, 0.5)
