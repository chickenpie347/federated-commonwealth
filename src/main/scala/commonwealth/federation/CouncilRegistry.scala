package commonwealth.federation

import commonwealth.domain.*

enum CouncilError:
  case MissingName
  case MissingPurpose
  case MissingRequiredCapabilities
  case DuplicateCouncil
  case CouncilInactive
  case ParticipantNotActive
  case CapabilityMismatch
  case AlreadyMember
  case NotMember

final case class CapabilityMatch(
    participantId: ParticipantId,
    matched: Set[String],
    missing: Set[String],
    score: Double
)

object CouncilRegistry:

  def create(
      council: Council,
      existing: Vector[Council]
  ): Either[CouncilError, Council] =
    if council.name.trim.isEmpty then Left(CouncilError.MissingName)
    else if council.purpose.trim.isEmpty then Left(CouncilError.MissingPurpose)
    else if council.requiredCapabilities.isEmpty then
      Left(CouncilError.MissingRequiredCapabilities)
    else if existing.exists(_.id == council.id) then
      Left(CouncilError.DuplicateCouncil)
    else Right(council)

  def matchCapabilities(
      participant: Participant,
      required: Set[String]
  ): CapabilityMatch =
    val matched = participant.capabilities.intersect(required)
    val missing = required.diff(participant.capabilities)
    val score =
      if required.isEmpty then 0.0
      else matched.size.toDouble / required.size.toDouble
    CapabilityMatch(participant.id, matched, missing, score)

  def addMember(
      council: Council,
      participant: Participant
  ): Either[CouncilError, Council] =
    if !council.active then Left(CouncilError.CouncilInactive)
    else if participant.status != ParticipantStatus.Active then
      Left(CouncilError.ParticipantNotActive)
    else if council.participantIds.contains(participant.id) then
      Left(CouncilError.AlreadyMember)
    else
      val matchResult = matchCapabilities(participant, council.requiredCapabilities)
      if matchResult.missing.nonEmpty then
        Left(CouncilError.CapabilityMismatch)
      else Right(council.copy(
        participantIds = council.participantIds + participant.id
      ))

  def removeMember(
      council: Council,
      participantId: ParticipantId
  ): Either[CouncilError, Council] =
    if !council.participantIds.contains(participantId) then
      Left(CouncilError.NotMember)
    else Right(council.copy(
      participantIds = council.participantIds - participantId
    ))

  def eligibleParticipants(
      council: Council,
      participants: Vector[Participant]
  ): Vector[CapabilityMatch] =
    participants
      .filter(_.status == ParticipantStatus.Active)
      .map(p => matchCapabilities(p, council.requiredCapabilities))
      .filter(_.matched.nonEmpty)
      .sortBy(m => (-m.score, m.participantId.value.toString))
