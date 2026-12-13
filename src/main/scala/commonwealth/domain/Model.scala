package commonwealth.domain

import java.time.Instant
import java.util.UUID

final case class ParticipantId(value: UUID) extends AnyVal
final case class CouncilId(value: UUID) extends AnyVal
final case class TaskId(value: UUID) extends AnyVal
final case class SubmissionId(value: UUID) extends AnyVal
final case class DecisionId(value: UUID) extends AnyVal
final case class MinorityReportId(value: UUID) extends AnyVal

object Ids:
  def participant(): ParticipantId = ParticipantId(UUID.randomUUID())
  def council(): CouncilId = CouncilId(UUID.randomUUID())
  def task(): TaskId = TaskId(UUID.randomUUID())
  def submission(): SubmissionId = SubmissionId(UUID.randomUUID())
  def decision(): DecisionId = DecisionId(UUID.randomUUID())
  def minorityReport(): MinorityReportId = MinorityReportId(UUID.randomUUID())

enum ParticipantStatus:
  case Proposed, Active, Suspended, Withdrawn, Retired

enum TaskMode:
  case Independent, Collaborative, Unspecified

enum TaskStatus:
  case Draft, ApprovalRequired, Ready, IndependentReview
  case CollaborativeReview, Synthesis, HumanReview
  case Approved, Rejected, Deferred, Blocked, Completed, Cancelled

enum DecisionStatus:
  case Proposed, Approved, Rejected, Deferred, Contested

enum Authority:
  case Analyse, Review, Recommend, Coordinate
  case ExecuteReversible, ExecuteExternal
  case ApproveGovernance, ApproveProject

enum ConflictType:
  case Factual, Interpretive, Policy, ProviderConstraint, Value, Authority

final case class Participant(
    id: ParticipantId,
    name: String,
    provider: String,
    modelIdentifier: Option[String],
    configurationVersion: Option[String],
    status: ParticipantStatus,
    workingRoles: Vector[String],
    capabilities: Set[String],
    limitations: Vector[String],
    governingFrameworks: Vector[String],
    createdAt: Instant,
    admittedAt: Option[Instant]
)

final case class WorkingRole(
    name: String,
    purpose: String,
    participantId: ParticipantId,
    proposed: Boolean
)

final case class Council(
    id: CouncilId,
    name: String,
    purpose: String,
    requiredCapabilities: Set[String],
    participantIds: Set[ParticipantId],
    active: Boolean,
    createdAt: Instant
)

final case class Task(
    id: TaskId,
    title: String,
    description: String,
    ownerId: ParticipantId,
    mode: TaskMode,
    status: TaskStatus,
    assignedParticipants: Vector[ParticipantId],
    requiredCapabilities: Set[String],
    requiresHumanApproval: Boolean,
    externalEffect: Boolean,
    createdAt: Instant,
    completedAt: Option[Instant]
)

final case class SourceReference(
    uri: String,
    description: Option[String],
    retrievedAt: Option[Instant]
)

final case class Claim(
    statement: String,
    confidence: Option[Double],
    sourceIds: Vector[String]
)

final case class Submission(
    id: SubmissionId,
    taskId: TaskId,
    participantId: ParticipantId,
    contentReference: String,
    claims: Vector[Claim],
    sources: Vector[SourceReference],
    version: Int,
    independent: Boolean,
    createdAt: Instant
)

final case class MinorityReport(
    id: MinorityReportId,
    taskId: TaskId,
    participantId: ParticipantId,
    disputedClaims: Vector[String],
    alternativePosition: String,
    supportingEvidence: Vector[SourceReference],
    createdAt: Instant
)

final case class Decision(
    id: DecisionId,
    taskId: TaskId,
    recommendation: String,
    supportingSubmissions: Vector[SubmissionId],
    dissentingReports: Vector[MinorityReportId],
    status: DecisionStatus,
    authorisedBy: Option[String],
    authorisedAt: Option[Instant]
)

final case class PermissionGrant(
    participantId: ParticipantId,
    authority: Authority,
    resourceScope: Set[String],
    grantedBy: String,
    expiresAt: Option[Instant]
)

final case class HandoverRecord(
    id: UUID,
    predecessorId: ParticipantId,
    successorId: ParticipantId,
    transferredRecords: Vector[String],
    transferredResponsibilities: Vector[String],
    excludedClaims: Vector[String],
    approvedBy: Option[String],
    createdAt: Instant
)
