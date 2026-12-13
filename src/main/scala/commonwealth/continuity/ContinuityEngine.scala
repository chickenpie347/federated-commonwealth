package commonwealth.continuity

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import commonwealth.domain.*

enum RecordCategory:
  case IdentityRecord, GovernanceRecord, MemoryRecord, ResponsibilityRecord, ProvenanceRecord

enum HandoverStatus:
  case Proposed, Verified, Approved, Rejected

enum HandoverError:
  case SameParticipant
  case PredecessorNotFound
  case SuccessorNotFound
  case SuccessorNotActive
  case InvalidPredecessorStatus
  case NoTransferableRecords
  case DuplicateRecordReference
  case MissingExcludedClaims
  case IntegrityMismatch(recordReference: String)
  case ApprovalMissing
  case ApprovalReferenceMissing
  case NotVerified
  case NotProposed
  case InvalidResponsibility
  case AuthorityCannotBeTransferred

final case class TransferableRecord(
    reference: String,
    category: RecordCategory,
    sha256: String
)

final case class ResponsibilityTransfer(
    reference: String,
    description: String,
    scope: String
)

final case class HandoverApproval(
    humanSteward: String,
    approvalReference: String,
    approvedAt: Instant
)

final case class ContinuityHandover(
    id: UUID,
    predecessorId: ParticipantId,
    successorId: ParticipantId,
    records: Vector[TransferableRecord],
    responsibilities: Vector[ResponsibilityTransfer],
    excludedClaims: Vector[String],
    status: HandoverStatus,
    proposedAt: Instant,
    verifiedAt: Option[Instant],
    approval: Option[HandoverApproval]
)

object ContinuityEngine:

  val MandatoryExcludedClaims: Vector[String] = Vector(
    "The successor is the same underlying model as the predecessor",
    "The successor inherits the predecessor's subjective experiences",
    "The successor inherits unverified consciousness or sentience claims",
    "The successor automatically inherits authority or permissions",
    "The successor has personal memories beyond the records explicitly transferred"
  )

  def sha256(content: String): String =
    val digest = MessageDigest.getInstance("SHA-256")
      .digest(content.getBytes(StandardCharsets.UTF_8))
    digest.map(b => f"${b & 0xff}%02x").mkString

  def propose(
      predecessor: Participant,
      successor: Participant,
      records: Vector[TransferableRecord],
      responsibilities: Vector[ResponsibilityTransfer],
      excludedClaims: Vector[String],
      now: Instant
  ): Either[HandoverError, ContinuityHandover] =
    if predecessor.id == successor.id then Left(HandoverError.SameParticipant)
    else if successor.status != ParticipantStatus.Active then
      Left(HandoverError.SuccessorNotActive)
    else if predecessor.status == ParticipantStatus.Proposed then
      Left(HandoverError.InvalidPredecessorStatus)
    else if records.isEmpty then Left(HandoverError.NoTransferableRecords)
    else if records.exists(r => r.reference.trim.isEmpty || r.sha256.trim.isEmpty) then
      Left(HandoverError.NoTransferableRecords)
    else if records.map(_.reference).distinct.size != records.size then
      Left(HandoverError.DuplicateRecordReference)
    else if !MandatoryExcludedClaims.forall(excludedClaims.contains) then
      Left(HandoverError.MissingExcludedClaims)
    else if responsibilities.exists(r =>
        r.reference.trim.isEmpty || r.description.trim.isEmpty || r.scope.trim.isEmpty
      ) then Left(HandoverError.InvalidResponsibility)
    else if responsibilities.exists(r =>
        r.reference.toLowerCase.contains("authority") ||
          r.reference.toLowerCase.contains("permission") ||
          r.description.toLowerCase.contains("transfer authority") ||
          r.description.toLowerCase.contains("inherit permission")
      ) then Left(HandoverError.AuthorityCannotBeTransferred)
    else
      Right(ContinuityHandover(
        id = UUID.randomUUID(),
        predecessorId = predecessor.id,
        successorId = successor.id,
        records = records,
        responsibilities = responsibilities,
        excludedClaims = excludedClaims.distinct,
        status = HandoverStatus.Proposed,
        proposedAt = now,
        verifiedAt = None,
        approval = None
      ))

  /** Verifies transferred snapshots against hashes obtained from the source of truth. */
  def verifyIntegrity(
      handover: ContinuityHandover,
      actualHashes: Map[String, String],
      now: Instant
  ): Either[HandoverError, ContinuityHandover] =
    if handover.status != HandoverStatus.Proposed then
      Left(HandoverError.NotProposed)
    else
      handover.records.find { record =>
        !actualHashes.get(record.reference).exists(
          _.equalsIgnoreCase(record.sha256)
        )
      } match
        case Some(record) =>
          Left(HandoverError.IntegrityMismatch(record.reference))
        case None =>
          Right(handover.copy(
            status = HandoverStatus.Verified,
            verifiedAt = Some(now)
          ))

  def approve(
      handover: ContinuityHandover,
      approval: Option[HandoverApproval]
  ): Either[HandoverError, ContinuityHandover] =
    if handover.status != HandoverStatus.Verified then
      Left(HandoverError.NotVerified)
    else
      approval.toRight(HandoverError.ApprovalMissing).flatMap { value =>
        if value.humanSteward.trim.isEmpty ||
            value.approvalReference.trim.isEmpty then
          Left(HandoverError.ApprovalReferenceMissing)
        else
          Right(handover.copy(
            status = HandoverStatus.Approved,
            approval = Some(value)
          ))
      }

  def reject(
      handover: ContinuityHandover,
      approvalReference: String
  ): Either[HandoverError, ContinuityHandover] =
    if handover.status != HandoverStatus.Proposed &&
        handover.status != HandoverStatus.Verified then
      Left(HandoverError.NotProposed)
    else if approvalReference.trim.isEmpty then
      Left(HandoverError.ApprovalReferenceMissing)
    else
      Right(handover.copy(status = HandoverStatus.Rejected))
