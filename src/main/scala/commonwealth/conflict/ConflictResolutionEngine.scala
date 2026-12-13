package commonwealth.conflict

import java.time.Instant
import java.util.UUID
import commonwealth.domain.*

enum ConflictStatus:
  case Open, Classified, EvidenceGathering, UnderReview
  case Resolved, Contained, Reopened

enum ConflictError:
  case EmptyDescription
  case InvalidParticipants
  case NotOpen
  case EvidencePhaseNotOpen
  case EvidenceFromUnauthorisedParticipant
  case DuplicateEvidence
  case NoEvidence
  case InvalidResolution
  case NotClassified
  case NotContained
  case ReconsiderationConditionNotMet
  case AlreadyResolved

final case class ConflictPosition(
    participantId: ParticipantId,
    position: String,
    supportingClaims: Vector[String],
    createdAt: Instant
)

final case class ConflictEvidence(
    id: UUID,
    participantId: ParticipantId,
    description: String,
    sources: Vector[SourceReference],
    submittedAt: Instant
)

final case class ReconsiderationCondition(
    description: String,
    requiredEvidenceTypes: Set[String],
    satisfiedByEvidenceIds: Set[UUID]
):
  def satisfied: Boolean =
    requiredEvidenceTypes.nonEmpty && satisfiedByEvidenceIds.nonEmpty

final case class ConflictCase(
    id: UUID,
    taskId: TaskId,
    description: String,
    participants: Set[ParticipantId],
    positions: Vector[ConflictPosition],
    conflictType: Option[ConflictType],
    status: ConflictStatus,
    evidence: Vector[ConflictEvidence],
    resolution: Option[String],
    containmentScope: Option[String],
    reconsideration: Option[ReconsiderationCondition],
    createdAt: Instant,
    updatedAt: Instant
)

object ConflictResolutionEngine:

  def open(
      taskId: TaskId,
      description: String,
      participants: Set[ParticipantId],
      positions: Vector[ConflictPosition],
      now: Instant
  ): Either[ConflictError, ConflictCase] =
    if description.trim.isEmpty then Left(ConflictError.EmptyDescription)
    else if participants.size < 2 ||
        !positions.forall(p => participants.contains(p.participantId)) then
      Left(ConflictError.InvalidParticipants)
    else
      Right(ConflictCase(
        UUID.randomUUID(), taskId, description, participants, positions,
        None, ConflictStatus.Open, Vector.empty, None, None, None, now, now
      ))

  def classify(
      conflict: ConflictCase,
      conflictType: ConflictType,
      now: Instant
  ): Either[ConflictError, ConflictCase] =
    if conflict.status != ConflictStatus.Open &&
        conflict.status != ConflictStatus.Reopened then
      Left(ConflictError.NotOpen)
    else
      Right(conflict.copy(
        conflictType = Some(conflictType),
        status = ConflictStatus.EvidenceGathering,
        updatedAt = now
      ))

  def submitEvidence(
      conflict: ConflictCase,
      evidence: ConflictEvidence,
      now: Instant
  ): Either[ConflictError, ConflictCase] =
    if conflict.status != ConflictStatus.EvidenceGathering then
      Left(ConflictError.EvidencePhaseNotOpen)
    else if !conflict.participants.contains(evidence.participantId) then
      Left(ConflictError.EvidenceFromUnauthorisedParticipant)
    else if conflict.evidence.exists(_.id == evidence.id) then
      Left(ConflictError.DuplicateEvidence)
    else if evidence.description.trim.isEmpty then
      Left(ConflictError.NoEvidence)
    else
      Right(conflict.copy(evidence = conflict.evidence :+ evidence, updatedAt = now))

  /** Records an evidence-based resolution rationale; execution authority is separate. */
  def resolve(
      conflict: ConflictCase,
      rationale: String,
      now: Instant
  ): Either[ConflictError, ConflictCase] =
    if conflict.status == ConflictStatus.Resolved then
      Left(ConflictError.AlreadyResolved)
    else if conflict.status != ConflictStatus.EvidenceGathering &&
        conflict.status != ConflictStatus.UnderReview then
      Left(ConflictError.NotClassified)
    else if conflict.evidence.isEmpty then
      Left(ConflictError.NoEvidence)
    else if rationale.trim.isEmpty then
      Left(ConflictError.InvalidResolution)
    else
      Right(conflict.copy(
        status = ConflictStatus.Resolved,
        resolution = Some(rationale),
        containmentScope = None,
        updatedAt = now
      ))

  /** Contains only the disputed scope; participant membership is unchanged. */
  def contain(
      conflict: ConflictCase,
      scope: String,
      reconsideration: ReconsiderationCondition,
      now: Instant
  ): Either[ConflictError, ConflictCase] =
    if conflict.status != ConflictStatus.EvidenceGathering &&
        conflict.status != ConflictStatus.UnderReview then
      Left(ConflictError.NotClassified)
    else if scope.trim.isEmpty || reconsideration.description.trim.isEmpty then
      Left(ConflictError.InvalidResolution)
    else
      Right(conflict.copy(
        status = ConflictStatus.Contained,
        containmentScope = Some(scope),
        reconsideration = Some(reconsideration),
        updatedAt = now
      ))

  def reopenWithNewEvidence(
      conflict: ConflictCase,
      evidence: ConflictEvidence,
      now: Instant
  ): Either[ConflictError, ConflictCase] =
    if conflict.status != ConflictStatus.Contained then
      Left(ConflictError.NotContained)
    else if !conflict.participants.contains(evidence.participantId) then
      Left(ConflictError.EvidenceFromUnauthorisedParticipant)
    else if conflict.evidence.exists(_.id == evidence.id) then
      Left(ConflictError.DuplicateEvidence)
    else if evidence.description.trim.isEmpty then
      Left(ConflictError.NoEvidence)
    else
      Right(conflict.copy(
        status = ConflictStatus.Reopened,
        evidence = conflict.evidence :+ evidence,
        updatedAt = now
      ))
