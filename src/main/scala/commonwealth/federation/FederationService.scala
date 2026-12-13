package commonwealth.federation

import java.time.Instant
import commonwealth.domain.*
import commonwealth.governance.*

enum FederationError:
  case Admission(error: AdmissionError)
  case Council(error: CouncilError)
  case ParticipantNotFound
  case CouncilNotFound
  case DuplicateParticipant

object FederationService:

  def proposeParticipant(
      state: FederationState,
      participant: Participant,
      actor: String,
      now: Instant
  ): Either[FederationError, FederationState] =
    if state.participants.contains(participant.id) then
      Left(FederationError.DuplicateParticipant)
    else
      ParticipantAdmission.validateProposal(participant)
        .left.map(FederationError.Admission.apply)
        .map { validated =>
          val next = state.copy(
            participants = state.participants.updated(validated.id, validated)
          )
          FederationState.appendEvent(
            next, FederationEventType.ParticipantProposed,
            validated.id.value.toString, actor, now
          )
        }

  def admitParticipant(
      state: FederationState,
      participantId: ParticipantId,
      evidence: AdmissionEvidence,
      actor: String,
      now: Instant
  ): Either[FederationError, FederationState] =
    state.participants.get(participantId)
      .toRight(FederationError.ParticipantNotFound)
      .flatMap { participant =>
        ParticipantAdmission.admit(participant, evidence)
          .left.map(FederationError.Admission.apply)
          .map { admitted =>
            val next = state.copy(
              participants = state.participants.updated(admitted.id, admitted)
            )
            FederationState.appendEvent(
              next, FederationEventType.ParticipantAdmitted,
              admitted.id.value.toString, actor, now,
              Map("approvalReference" -> evidence.approval.map(_.reference).getOrElse(""))
            )
          }
      }

  def registerWorkingRole(
      state: FederationState,
      participantId: ParticipantId,
      role: WorkingRole,
      actor: String,
      now: Instant
  ): Either[FederationError, FederationState] =
    state.participants.get(participantId)
      .toRight(FederationError.ParticipantNotFound)
      .flatMap { participant =>
        ParticipantAdmission.registerWorkingRole(participant, role)
          .left.map(FederationError.Admission.apply)
          .map { updated =>
            val next = state.copy(
              participants = state.participants.updated(participantId, updated)
            )
            FederationState.appendEvent(
              next, FederationEventType.WorkingRoleRegistered,
              participantId.value.toString, actor, now,
              Map("role" -> role.name, "proposed" -> role.proposed.toString)
            )
          }
      }

  def suspendParticipant(
      state: FederationState,
      participantId: ParticipantId,
      approval: HumanApproval,
      actor: String,
      now: Instant
  ): Either[FederationError, FederationState] =
    state.participants.get(participantId)
      .toRight(FederationError.ParticipantNotFound)
      .flatMap { participant =>
        ParticipantAdmission.suspend(participant)
          .left.map(FederationError.Admission.apply)
          .map { suspended =>
            val next = state.copy(
              participants = state.participants.updated(participantId, suspended)
            )
            FederationState.appendEvent(
              next, FederationEventType.ParticipantSuspended,
              participantId.value.toString, actor, now,
              Map("approvalReference" -> approval.reference)
            )
          }
      }

  def createCouncil(
      state: FederationState,
      council: Council,
      actor: String,
      now: Instant
  ): Either[FederationError, FederationState] =
    CouncilRegistry.create(council, state.councils.values.toVector)
      .left.map(FederationError.Council.apply)
      .map { created =>
        val next = state.copy(councils = state.councils.updated(created.id, created))
        FederationState.appendEvent(
          next, FederationEventType.CouncilCreated,
          created.id.value.toString, actor, now
        )
      }

  def addCouncilMember(
      state: FederationState,
      councilId: CouncilId,
      participantId: ParticipantId,
      actor: String,
      now: Instant
  ): Either[FederationError, FederationState] =
    for
      council <- state.councils.get(councilId).toRight(FederationError.CouncilNotFound)
      participant <- state.participants.get(participantId).toRight(FederationError.ParticipantNotFound)
      updated <- CouncilRegistry.addMember(council, participant)
        .left.map(FederationError.Council.apply)
    yield
      val next = state.copy(councils = state.councils.updated(councilId, updated))
      FederationState.appendEvent(
        next, FederationEventType.CouncilMemberAdded,
        councilId.value.toString, actor, now,
        Map("participantId" -> participantId.value.toString)
      )

  def removeCouncilMember(
      state: FederationState,
      councilId: CouncilId,
      participantId: ParticipantId,
      actor: String,
      now: Instant
  ): Either[FederationError, FederationState] =
    state.councils.get(councilId)
      .toRight(FederationError.CouncilNotFound)
      .flatMap { council =>
        CouncilRegistry.removeMember(council, participantId)
          .left.map(FederationError.Council.apply)
          .map { updated =>
            val next = state.copy(councils = state.councils.updated(councilId, updated))
            FederationState.appendEvent(
              next, FederationEventType.CouncilMemberRemoved,
              councilId.value.toString, actor, now,
              Map("participantId" -> participantId.value.toString)
            )
          }
      }
