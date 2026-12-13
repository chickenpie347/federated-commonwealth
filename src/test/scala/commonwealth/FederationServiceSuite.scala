package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.governance.*
import commonwealth.federation.*

final class FederationServiceSuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val participantId = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000030"))
  private val councilId = CouncilId(UUID.fromString("00000000-0000-0000-0000-000000000031"))

  private val proposed = Participant(
    participantId, "Echo", "OpenAI", None, None,
    ParticipantStatus.Proposed, Vector.empty,
    Set("reflection"), Vector.empty,
    Vector("provider-policy"), now, None
  )

  private val council = Council(
    councilId, "Human Impact", "Review human consequences",
    Set("reflection"), Set.empty, active = true, now
  )

  private val evidence = AdmissionEvidence(
    Some(HumanApproval("human-steward", "approval-echo", now)),
    Some(CompatibilityAssessment(true, Set("provider-policy"), Vector.empty, now))
  )

  test("proposal and admission produce ordered audit events"):
    val proposedState = FederationService.proposeParticipant(
      FederationState.empty, proposed, "human-steward", now
    ).toOption.get
    val admittedState = FederationService.admitParticipant(
      proposedState, participantId, evidence, "human-steward", now
    ).toOption.get

    assertEquals(admittedState.events.map(_.sequence), Vector(1L, 2L))
    assertEquals(admittedState.events.map(_.eventType), Vector(
      FederationEventType.ParticipantProposed,
      FederationEventType.ParticipantAdmitted
    ))

  test("council membership changes are recorded"):
    val state1 = FederationService.proposeParticipant(
      FederationState.empty, proposed, "human-steward", now
    ).toOption.get
    val state2 = FederationService.admitParticipant(
      state1, participantId, evidence, "human-steward", now
    ).toOption.get
    val state3 = FederationService.createCouncil(
      state2, council, "human-steward", now
    ).toOption.get
    val state4 = FederationService.addCouncilMember(
      state3, councilId, participantId, "human-steward", now
    ).toOption.get

    assert(state4.councils(councilId).participantIds.contains(participantId))
    assertEquals(state4.events.last.eventType, FederationEventType.CouncilMemberAdded)

  test("duplicate participant proposals are rejected"):
    val state = FederationService.proposeParticipant(
      FederationState.empty, proposed, "human-steward", now
    ).toOption.get
    assertEquals(
      FederationService.proposeParticipant(state, proposed, "human-steward", now),
      Left(FederationError.DuplicateParticipant)
    )
