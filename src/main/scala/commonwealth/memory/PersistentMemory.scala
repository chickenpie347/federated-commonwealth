package commonwealth.memory

import java.time.Instant
import java.util.UUID
import commonwealth.domain.ParticipantId

final case class MemoryRecordId(value: UUID) extends AnyVal
final case class GovernanceDocumentId(value: UUID) extends AnyVal
final case class AuditEventId(value: UUID) extends AnyVal

object MemoryIds:
  def memoryRecord(): MemoryRecordId = MemoryRecordId(UUID.randomUUID())
  def governanceDocument(): GovernanceDocumentId = GovernanceDocumentId(UUID.randomUUID())
  def auditEvent(): AuditEventId = AuditEventId(UUID.randomUUID())

enum MemoryCategory:
  case Identity, Project, Task, Decision, Research, Preference, Operational

enum RecordStatus:
  case Active, Superseded, Archived, Withdrawn

enum AccessLevel:
  case Private, Participants, Council, StewardOnly

final case class Provenance(
    origin: String,
    author: String,
    createdAt: Instant,
    sourceReferences: Vector[String],
    contentSha256: String
)

final case class RetentionPolicy(
    retainUntil: Option[Instant],
    reviewAt: Option[Instant],
    rationale: String,
    legalHold: Boolean
)

final case class MemoryRecord(
    id: MemoryRecordId,
    logicalKey: String,
    version: Int,
    category: MemoryCategory,
    title: String,
    contentReference: String,
    participantOwner: Option[ParticipantId],
    access: AccessLevel,
    status: RecordStatus,
    provenance: Provenance,
    retention: RetentionPolicy,
    supersedes: Option[MemoryRecordId],
    createdAt: Instant
)

final case class GovernanceDocument(
    id: GovernanceDocumentId,
    documentKey: String,
    version: String,
    title: String,
    contentReference: String,
    contentSha256: String,
    status: GovernanceDocumentStatus,
    adoptedBy: Option[String],
    adoptedAt: Option[Instant],
    supersedes: Option[GovernanceDocumentId],
    createdAt: Instant
)

enum GovernanceDocumentStatus:
  case Draft, Proposed, Accepted, Superseded, Withdrawn

final case class AuditEvent(
    id: AuditEventId,
    sequence: Long,
    occurredAt: Instant,
    actor: String,
    action: String,
    aggregateType: String,
    aggregateId: String,
    payloadReference: String,
    previousHash: String,
    eventHash: String
)

final case class NewAuditEvent(
    occurredAt: Instant,
    actor: String,
    action: String,
    aggregateType: String,
    aggregateId: String,
    payloadReference: String
)

enum MemoryError:
  case InvalidField(name: String)
  case InvalidVersion(expected: Int, actual: Int)
  case DuplicateLogicalKey(key: String)
  case MissingPredecessor(id: MemoryRecordId)
  case InvalidSupersession(id: MemoryRecordId)
  case HashMismatch(expected: String, actual: String)
  case RetentionViolation(reason: String)
  case InvalidGovernanceTransition(from: GovernanceDocumentStatus, to: GovernanceDocumentStatus)
  case AuditChainMismatch(sequence: Long)

object PersistentMemory:
  private val Sha256Pattern = "^[a-fA-F0-9]{64}$".r

  def validate(record: MemoryRecord): Either[MemoryError, MemoryRecord] =
    if record.logicalKey.trim.isEmpty then Left(MemoryError.InvalidField("logicalKey"))
    else if record.title.trim.isEmpty then Left(MemoryError.InvalidField("title"))
    else if record.contentReference.trim.isEmpty then Left(MemoryError.InvalidField("contentReference"))
    else if record.version < 1 then Left(MemoryError.InvalidField("version"))
    else if record.provenance.origin.trim.isEmpty then Left(MemoryError.InvalidField("provenance.origin"))
    else if record.provenance.author.trim.isEmpty then Left(MemoryError.InvalidField("provenance.author"))
    else if !Sha256Pattern.matches(record.provenance.contentSha256) then
      Left(MemoryError.InvalidField("provenance.contentSha256"))
    else if record.retention.rationale.trim.isEmpty then Left(MemoryError.InvalidField("retention.rationale"))
    else Right(record)

  def validateNextVersion(
      existing: Option[MemoryRecord],
      candidate: MemoryRecord
  ): Either[MemoryError, MemoryRecord] =
    existing match
      case None if candidate.version != 1 =>
        Left(MemoryError.InvalidVersion(1, candidate.version))
      case None => validate(candidate)
      case Some(previous) if candidate.logicalKey != previous.logicalKey =>
        Left(MemoryError.DuplicateLogicalKey(candidate.logicalKey))
      case Some(previous) if candidate.version != previous.version + 1 =>
        Left(MemoryError.InvalidVersion(previous.version + 1, candidate.version))
      case Some(previous) if !candidate.supersedes.contains(previous.id) =>
        Left(MemoryError.InvalidSupersession(previous.id))
      case Some(_) => validate(candidate)

  def validateRetentionDeletion(record: MemoryRecord, now: Instant): Either[MemoryError, Unit] =
    if record.retention.legalHold then
      Left(MemoryError.RetentionViolation("Record is under legal hold"))
    else if record.retention.retainUntil.exists(_.isAfter(now)) then
      Left(MemoryError.RetentionViolation("Retention period has not expired"))
    else Right(())

  def validateGovernanceTransition(
      from: GovernanceDocumentStatus,
      to: GovernanceDocumentStatus
  ): Either[MemoryError, Unit] =
    val allowed = (from, to) match
      case (GovernanceDocumentStatus.Draft, GovernanceDocumentStatus.Proposed) => true
      case (GovernanceDocumentStatus.Proposed, GovernanceDocumentStatus.Accepted) => true
      case (GovernanceDocumentStatus.Proposed, GovernanceDocumentStatus.Withdrawn) => true
      case (GovernanceDocumentStatus.Accepted, GovernanceDocumentStatus.Superseded) => true
      case (GovernanceDocumentStatus.Draft, GovernanceDocumentStatus.Withdrawn) => true
      case _ => false
    if allowed then Right(())
    else Left(MemoryError.InvalidGovernanceTransition(from, to))

object AuditChain:
  val GenesisHash = "0" * 64

  private def canonical(event: NewAuditEvent, sequence: Long, previousHash: String): String =
    Vector(
      sequence.toString,
      event.occurredAt.toString,
      event.actor,
      event.action,
      event.aggregateType,
      event.aggregateId,
      event.payloadReference,
      previousHash
    ).mkString("|")

  private def sha256(value: String): String =
    val bytes = java.security.MessageDigest.getInstance("SHA-256")
      .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))
    bytes.map(b => f"${b & 0xff}%02x").mkString

  def append(
      event: NewAuditEvent,
      previous: Option[AuditEvent]
  ): AuditEvent =
    val sequence = previous.fold(1L)(_.sequence + 1L)
    val previousHash = previous.fold(GenesisHash)(_.eventHash)
    val hash = sha256(canonical(event, sequence, previousHash))
    AuditEvent(
      MemoryIds.auditEvent(),
      sequence,
      event.occurredAt,
      event.actor,
      event.action,
      event.aggregateType,
      event.aggregateId,
      event.payloadReference,
      previousHash,
      hash
    )

  def verify(events: Vector[AuditEvent]): Either[MemoryError, Unit] =
    var expectedSequence = 1L
    var expectedPrevious = GenesisHash
    var valid = true
    events.foreach { event =>
      val reconstructed = NewAuditEvent(
        event.occurredAt,
        event.actor,
        event.action,
        event.aggregateType,
        event.aggregateId,
        event.payloadReference
      )
      val expected = append(reconstructed, if expectedSequence == 1L then None else
        events.find(_.sequence == expectedSequence - 1L))
      if event.sequence != expectedSequence ||
          event.previousHash != expectedPrevious ||
          event.eventHash != expected.eventHash then valid = false
      expectedPrevious = event.eventHash
      expectedSequence += 1L
    }
    if valid then Right(()) else Left(MemoryError.AuditChainMismatch(expectedSequence - 1L))
