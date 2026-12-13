package commonwealth.workflow

import java.time.Instant
import java.util.UUID
import commonwealth.domain.*

enum CollaborationPhase:
  case FirstPassOpen, CrossReviewOpen, SynthesisOpen, Closed

enum CollaborationError:
  case WrongTaskMode, InvalidPhase, ParticipantNotAssigned, ParticipantInactive
  case DuplicateSubmission, MissingFirstPassSubmissions, SelfReviewNotAllowed
  case ReviewTargetNotFound, DuplicateReview, InvalidMinorityReport
  case SynthesisRequiresAllReviews, DecisionAlreadyExists

final case class CrossReview(
    id: UUID,
    taskId: TaskId,
    reviewerId: ParticipantId,
    submissionId: SubmissionId,
    assessment: String,
    identifiedIssues: Vector[String],
    supportingEvidence: Vector[SourceReference],
    createdAt: Instant
)

final case class CollaborationSession(
    task: Task,
    phase: CollaborationPhase,
    submissions: Vector[Submission],
    reviews: Vector[CrossReview],
    minorityReports: Vector[MinorityReport],
    decision: Option[Decision],
    openedAt: Instant,
    firstPassClosedAt: Option[Instant]
)

final case class ReviewAssignment(reviewerId: ParticipantId, submissionId: SubmissionId)

object CollaborationEngine:
  def open(
      task: Task,
      participants: Map[ParticipantId, Participant],
      now: Instant
  ): Either[CollaborationError, CollaborationSession] =
    if task.mode != TaskMode.Independent then Left(CollaborationError.WrongTaskMode)
    else if task.status != TaskStatus.IndependentReview then Left(CollaborationError.InvalidPhase)
    else if task.assignedParticipants.isEmpty || !task.assignedParticipants.forall(participants.contains) then
      Left(CollaborationError.ParticipantNotAssigned)
    else if !task.assignedParticipants.forall(id => participants(id).status == ParticipantStatus.Active) then
      Left(CollaborationError.ParticipantInactive)
    else Right(CollaborationSession(task, CollaborationPhase.FirstPassOpen,
      Vector.empty, Vector.empty, Vector.empty, None, now, None))

  def submitFirstPass(
      session: CollaborationSession,
      submission: Submission,
      participants: Map[ParticipantId, Participant]
  ): Either[CollaborationError, CollaborationSession] =
    if session.phase != CollaborationPhase.FirstPassOpen then Left(CollaborationError.InvalidPhase)
    else if submission.taskId != session.task.id || !session.task.assignedParticipants.contains(submission.participantId) then
      Left(CollaborationError.ParticipantNotAssigned)
    else if !participants.get(submission.participantId).exists(_.status == ParticipantStatus.Active) then
      Left(CollaborationError.ParticipantInactive)
    else if !submission.independent then Left(CollaborationError.InvalidPhase)
    else if session.submissions.exists(_.participantId == submission.participantId) then
      Left(CollaborationError.DuplicateSubmission)
    else Right(session.copy(submissions = session.submissions :+ submission))

  /** During first-pass collection, callers can retrieve only their own submission. */
  def visibleSubmissions(session: CollaborationSession, requester: ParticipantId): Vector[Submission] =
    session.phase match
      case CollaborationPhase.FirstPassOpen => session.submissions.filter(_.participantId == requester)
      case _ => session.submissions

  def closeFirstPass(session: CollaborationSession, now: Instant): Either[CollaborationError, CollaborationSession] =
    if session.phase != CollaborationPhase.FirstPassOpen then Left(CollaborationError.InvalidPhase)
    else if session.submissions.map(_.participantId).toSet != session.task.assignedParticipants.toSet then
      Left(CollaborationError.MissingFirstPassSubmissions)
    else Right(session.copy(phase = CollaborationPhase.CrossReviewOpen, firstPassClosedAt = Some(now)))

  def expectedReviewAssignments(session: CollaborationSession): Vector[ReviewAssignment] =
    if session.phase != CollaborationPhase.CrossReviewOpen then Vector.empty
    else session.task.assignedParticipants.flatMap { reviewer =>
      session.submissions.filterNot(_.participantId == reviewer)
        .map(s => ReviewAssignment(reviewer, s.id))
    }

  def submitReview(
      session: CollaborationSession,
      review: CrossReview,
      participants: Map[ParticipantId, Participant]
  ): Either[CollaborationError, CollaborationSession] =
    if session.phase != CollaborationPhase.CrossReviewOpen then Left(CollaborationError.InvalidPhase)
    else if !session.task.assignedParticipants.contains(review.reviewerId) then
      Left(CollaborationError.ParticipantNotAssigned)
    else if !participants.get(review.reviewerId).exists(_.status == ParticipantStatus.Active) then
      Left(CollaborationError.ParticipantInactive)
    else if review.taskId != session.task.id || !session.submissions.exists(_.id == review.submissionId) then
      Left(CollaborationError.ReviewTargetNotFound)
    else if session.submissions.find(_.id == review.submissionId).exists(_.participantId == review.reviewerId) then
      Left(CollaborationError.SelfReviewNotAllowed)
    else if session.reviews.exists(r => r.reviewerId == review.reviewerId && r.submissionId == review.submissionId) then
      Left(CollaborationError.DuplicateReview)
    else Right(session.copy(reviews = session.reviews :+ review))

  def closeCrossReview(session: CollaborationSession): Either[CollaborationError, CollaborationSession] =
    if session.phase != CollaborationPhase.CrossReviewOpen then Left(CollaborationError.InvalidPhase)
    else
      val expected = expectedReviewAssignments(session).toSet
      val actual = session.reviews.map(r => ReviewAssignment(r.reviewerId, r.submissionId)).toSet
      if actual != expected then Left(CollaborationError.SynthesisRequiresAllReviews)
      else Right(session.copy(phase = CollaborationPhase.SynthesisOpen))

  def submitMinorityReport(
      session: CollaborationSession,
      report: MinorityReport
  ): Either[CollaborationError, CollaborationSession] =
    if session.phase != CollaborationPhase.SynthesisOpen && session.phase != CollaborationPhase.CrossReviewOpen then
      Left(CollaborationError.InvalidPhase)
    else if report.taskId != session.task.id || !session.task.assignedParticipants.contains(report.participantId) ||
        report.alternativePosition.trim.isEmpty then Left(CollaborationError.InvalidMinorityReport)
    else if session.minorityReports.exists(_.id == report.id) then Left(CollaborationError.InvalidMinorityReport)
    else Right(session.copy(minorityReports = session.minorityReports :+ report))

  def synthesize(
      session: CollaborationSession,
      recommendation: String,
      supportingSubmissions: Vector[SubmissionId]
  ): Either[CollaborationError, CollaborationSession] =
    if session.phase != CollaborationPhase.SynthesisOpen then Left(CollaborationError.InvalidPhase)
    else if session.decision.nonEmpty then Left(CollaborationError.DecisionAlreadyExists)
    else if recommendation.trim.isEmpty || !supportingSubmissions.forall(id => session.submissions.exists(_.id == id)) then
      Left(CollaborationError.InvalidMinorityReport)
    else
      val decision = Decision(Ids.decision(), session.task.id, recommendation,
        supportingSubmissions.distinct, session.minorityReports.map(_.id),
        DecisionStatus.Proposed, None, None)
      Right(session.copy(phase = CollaborationPhase.Closed, decision = Some(decision)))
