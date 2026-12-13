package commonwealth.memory

import scala.concurrent.Future

/** Persistence ports. Implementations must enforce access checks and transactions. */
trait MemoryRecordRepository:
  def findLatest(logicalKey: String): Future[Option[MemoryRecord]]
  def findById(id: MemoryRecordId): Future[Option[MemoryRecord]]
  def appendVersion(record: MemoryRecord): Future[Either[MemoryError, MemoryRecord]]
  def listVisible(actor: String, participantId: Option[String]): Future[Vector[MemoryRecord]]
  def archive(id: MemoryRecordId, actor: String, at: java.time.Instant): Future[Either[MemoryError, Unit]]

trait GovernanceDocumentRepository:
  def find(documentKey: String, version: String): Future[Option[GovernanceDocument]]
  def append(document: GovernanceDocument): Future[GovernanceDocument]
  def transition(
      id: GovernanceDocumentId,
      expected: GovernanceDocumentStatus,
      next: GovernanceDocumentStatus,
      actor: String,
      at: java.time.Instant
  ): Future[Either[MemoryError, GovernanceDocument]]

trait AuditEventRepository:
  /** Must allocate sequence and append atomically under concurrent writers. */
  def append(event: NewAuditEvent): Future[AuditEvent]
  def readFrom(sequence: Long, limit: Int): Future[Vector[AuditEvent]]
  def verifyFromGenesis(): Future[Either[MemoryError, Unit]]
