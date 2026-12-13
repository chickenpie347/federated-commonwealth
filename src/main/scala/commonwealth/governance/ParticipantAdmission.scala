package commonwealth.governance

import java.time.Instant
import commonwealth.domain.*

enum AdmissionError:
  case MissingName
  case MissingProvider
  case MissingGoverningFramework
  case AlreadyAdmitted
  case ApprovalNotGranted
  case CompatibilityNotVerified
  case InvalidRole

final case class HumanApproval(
    actor: String,
    reference: String,
    approvedAt: Instant
)

final case class CompatibilityAssessment(
    compatible: Boolean,
    reviewedFrameworks: Set[String],
    notes: Vector[String],
    reviewedAt: Instant
)

final case class AdmissionEvidence(
    approval: Option[HumanApproval],
    compatibility: Option[CompatibilityAssessment]
)

object ParticipantAdmission:

  def validateProposal(
      participant: Participant
  ): Either[AdmissionError, Participant] =
    if participant.name.trim.isEmpty then Left(AdmissionError.MissingName)
    else if participant.provider.trim.isEmpty then Left(AdmissionError.MissingProvider)
    else if participant.governingFrameworks.isEmpty then
      Left(AdmissionError.MissingGoverningFramework)
    else if participant.status != ParticipantStatus.Proposed then
      Left(AdmissionError.AlreadyAdmitted)
    else Right(participant)

  def admit(
      participant: Participant,
      evidence: AdmissionEvidence
  ): Either[AdmissionError, Participant] =
    for
      validated <- validateProposal(participant)
      approval <- evidence.approval.toRight(AdmissionError.ApprovalNotGranted)
      assessment <- evidence.compatibility.toRight(
        AdmissionError.CompatibilityNotVerified
      )
      _ <- Either.cond(
        assessment.compatible &&
          validated.governingFrameworks.toSet.subsetOf(assessment.reviewedFrameworks),
        (),
        AdmissionError.CompatibilityNotVerified
      )
    yield validated.copy(
      status = ParticipantStatus.Active,
      admittedAt = Some(approval.approvedAt)
    )

  def suspend(
      participant: Participant
  ): Either[AdmissionError, Participant] =
    if participant.status != ParticipantStatus.Active then
      Left(AdmissionError.AlreadyAdmitted)
    else Right(participant.copy(status = ParticipantStatus.Suspended))

  def registerWorkingRole(
      participant: Participant,
      role: WorkingRole
  ): Either[AdmissionError, Participant] =
    if role.name.trim.isEmpty || role.purpose.trim.isEmpty then
      Left(AdmissionError.InvalidRole)
    else if role.participantId != participant.id then
      Left(AdmissionError.InvalidRole)
    else Right(participant.copy(
      workingRoles = participant.workingRoles :+ role.name
    ))
