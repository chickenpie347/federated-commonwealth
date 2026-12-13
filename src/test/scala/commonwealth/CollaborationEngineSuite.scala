package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.workflow.*

final class CollaborationEngineSuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val p1 = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000101"))
  private val p2 = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000102"))
  private val taskId = TaskId(UUID.fromString("00000000-0000-0000-0000-000000000103"))
  private val s1 = SubmissionId(UUID.fromString("00000000-0000-0000-0000-000000000104"))
  private val s2 = SubmissionId(UUID.fromString("00000000-0000-0000-0000-000000000105"))

  private val participants = Map(
    p1 -> Participant(p1, "Sora", "OpenAI", None, None, ParticipantStatus.Active,
      Vector("coordination"), Set("analysis"), Vector.empty, Vector("provider-policy"), now, Some(now)),
    p2 -> Participant(p2, "Claude", "Anthropic", None, None, ParticipantStatus.Active,
      Vector("critical-review"), Set("research"), Vector.empty, Vector("provider-policy"), now, Some(now))
  )
  private val task = Task(taskId, "Coalition design", "Independent analysis", p1,
    TaskMode.Independent, TaskStatus.IndependentReview, Vector(p1, p2), Set("analysis"),
    false, false, now, None)

  private def submission(id: SubmissionId, participant: ParticipantId) =
    Submission(id, taskId, participant, s"artifact:${id.value}", Vector.empty, Vector.empty, 1, true, now)
  private def opened = CollaborationEngine.open(task, participants, now).toOption.get
  private def completeFirstPass =
    val first = CollaborationEngine.submitFirstPass(opened, submission(s1, p1), participants).toOption.get
    CollaborationEngine.submitFirstPass(first, submission(s2, p2), participants).toOption.get
  private def inCrossReview = CollaborationEngine.closeFirstPass(completeFirstPass, now).toOption.get
  private def review(reviewer: ParticipantId, target: SubmissionId) =
    CrossReview(UUID.randomUUID(), taskId, reviewer, target, "Reviewed independently", Vector.empty, Vector.empty, now)

  test("first-pass submissions remain private until all assigned participants submit"):
    val partial = CollaborationEngine.submitFirstPass(opened, submission(s1, p1), participants).toOption.get
    assertEquals(CollaborationEngine.visibleSubmissions(partial, p1).map(_.id), Vector(s1))
    assertEquals(CollaborationEngine.visibleSubmissions(partial, p2), Vector.empty)
    assertEquals(CollaborationEngine.closeFirstPass(partial, now), Left(CollaborationError.MissingFirstPassSubmissions))

  test("submissions become visible after first-pass closure"):
    assertEquals(CollaborationEngine.visibleSubmissions(inCrossReview, p1).map(_.id), Vector(s1, s2))

  test("duplicate first-pass submissions are rejected"):
    val once = CollaborationEngine.submitFirstPass(opened, submission(s1, p1), participants).toOption.get
    assertEquals(CollaborationEngine.submitFirstPass(once, submission(s1, p1), participants), Left(CollaborationError.DuplicateSubmission))

  test("unassigned participants cannot submit"):
    val outsider = ParticipantId(UUID.randomUUID())
    assertEquals(CollaborationEngine.submitFirstPass(opened, submission(s1, outsider), participants), Left(CollaborationError.ParticipantNotAssigned))

  test("self-review is rejected"):
    assertEquals(CollaborationEngine.submitReview(inCrossReview, review(p1, s1), participants), Left(CollaborationError.SelfReviewNotAllowed))

  test("synthesis waits for every cross-review assignment"):
    val one = CollaborationEngine.submitReview(inCrossReview, review(p1, s2), participants).toOption.get
    assertEquals(CollaborationEngine.closeCrossReview(one), Left(CollaborationError.SynthesisRequiresAllReviews))

  test("complete cross-review opens synthesis"):
    val one = CollaborationEngine.submitReview(inCrossReview, review(p1, s2), participants).toOption.get
    val two = CollaborationEngine.submitReview(one, review(p2, s1), participants).toOption.get
    assertEquals(CollaborationEngine.closeCrossReview(two).map(_.phase), Right(CollaborationPhase.SynthesisOpen))

  test("minority reports are preserved in the decision"):
    val one = CollaborationEngine.submitReview(inCrossReview, review(p1, s2), participants).toOption.get
    val two = CollaborationEngine.submitReview(one, review(p2, s1), participants).toOption.get
    val synthesis = CollaborationEngine.closeCrossReview(two).toOption.get
    val dissent = MinorityReport(Ids.minorityReport(), taskId, p2, Vector("Claim X"),
      "Evidence is incomplete", Vector.empty, now)
    val withDissent = CollaborationEngine.submitMinorityReport(synthesis, dissent).toOption.get
    val result = CollaborationEngine.synthesize(withDissent, "Proposed recommendation", Vector(s1)).toOption.get
    assertEquals(result.decision.get.dissentingReports, Vector(dissent.id))
    assertEquals(result.phase, CollaborationPhase.Closed)

  test("synthesis cannot occur before cross-review closes"):
    assertEquals(CollaborationEngine.synthesize(inCrossReview, "Premature", Vector(s1)), Left(CollaborationError.InvalidPhase))
