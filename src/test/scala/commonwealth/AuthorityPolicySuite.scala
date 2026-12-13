package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.governance.*
import commonwealth.governance.AuthorisationResult.*

final class AuthorityPolicySuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val participantId = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000001"))

  private val participant = Participant(
    id = participantId,
    name = "Sora",
    provider = "OpenAI",
    modelIdentifier = None,
    configurationVersion = Some("prototype"),
    status = ParticipantStatus.Active,
    workingRoles = Vector("coordination"),
    capabilities = Set("analysis"),
    limitations = Vector.empty,
    governingFrameworks = Vector("provider-policy"),
    createdAt = now,
    admittedAt = Some(now)
  )

  private def grant(authority: Authority, scope: Set[String] = Set("task-1")) =
    PermissionGrant(participantId, authority, scope, "human-steward", None)

  test("allows an active participant with a matching scoped grant"):
    assertEquals(
      AuthorityPolicy.authorise(participant, Some(grant(Authority.Review)), Authority.Review, "task-1", false, now),
      Allowed
    )

  test("denies governance approval to an AI participant"):
    val result = AuthorityPolicy.authorise(
      participant, Some(grant(Authority.ApproveGovernance)),
      Authority.ApproveGovernance, "constitution", true, now
    )
    assertEquals(result, Denied("Authority is reserved for the human steward"))

  test("requires human approval for external actions"):
    val result = AuthorityPolicy.authorise(
      participant, Some(grant(Authority.ExecuteExternal)),
      Authority.ExecuteExternal, "task-1", false, now
    )
    assertEquals(result, Denied("Explicit human approval is required for external actions"))

  test("denies permissions outside their resource scope"):
    val result = AuthorityPolicy.authorise(
      participant, Some(grant(Authority.Review)),
      Authority.Review, "task-2", false, now
    )
    assertEquals(result, Denied("Resource is outside the permission scope"))

  test("denies suspended participants"):
    val suspended = participant.copy(status = ParticipantStatus.Suspended)
    val result = AuthorityPolicy.authorise(
      suspended, Some(grant(Authority.Review)),
      Authority.Review, "task-1", false, now
    )
    assertEquals(result, Denied("Participant is not active"))

  test("denies expired grants"):
    val expired = grant(Authority.Review).copy(expiresAt = Some(now.minusSeconds(1)))
    val result = AuthorityPolicy.authorise(
      participant, Some(expired), Authority.Review, "task-1", false, now
    )
    assertEquals(result, Denied("Permission has expired"))
