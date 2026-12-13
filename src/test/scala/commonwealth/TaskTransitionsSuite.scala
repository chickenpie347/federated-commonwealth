package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.workflow.*
import commonwealth.workflow.TransitionError.*

final class TaskTransitionsSuite extends FunSuite:
  private val participant = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000001"))
  private val now = Instant.parse("2026-12-13T10:00:00Z")

  private def task(
      mode: TaskMode = TaskMode.Independent,
      approval: Boolean = false,
      external: Boolean = false
  ) = Task(
    id = TaskId(UUID.fromString("00000000-0000-0000-0000-000000000002")),
    title = "Coalition analysis",
    description = "Evaluate a federation proposal",
    ownerId = participant,
    mode = mode,
    status = TaskStatus.Draft,
    assignedParticipants = Vector(participant),
    requiredCapabilities = Set("analysis"),
    requiresHumanApproval = approval,
    externalEffect = external,
    createdAt = now,
    completedAt = None
  )

  test("requires explicit task mode"):
    assertEquals(TaskTransitions.submit(task(TaskMode.Unspecified)), Left(MissingRequirement("Task mode must be specified")))

  test("routes independent tasks into independent review"):
    val ready = TaskTransitions.submit(task()).toOption.get
    val reviewing = TaskTransitions.beginExecution(ready).toOption.get
    assertEquals(reviewing.status, TaskStatus.IndependentReview)

  test("requires human approval when configured"):
    val submitted = TaskTransitions.submit(task(approval = true)).toOption.get
    assertEquals(submitted.status, TaskStatus.ApprovalRequired)
    val ready = TaskTransitions.recordHumanApproval(submitted, approved = true).toOption.get
    assertEquals(ready.status, TaskStatus.Ready)

  test("rejects a task when human approval is refused"):
    val submitted = TaskTransitions.submit(task(approval = true)).toOption.get
    val rejected = TaskTransitions.recordHumanApproval(submitted, approved = false).toOption.get
    assertEquals(rejected.status, TaskStatus.Rejected)

  test("requires human review before an external-effect task completes"):
    val ready = TaskTransitions.submit(task(external = true)).toOption.get
    val reviewing = TaskTransitions.beginExecution(ready).toOption.get
    val synthesis = TaskTransitions.beginSynthesis(reviewing).toOption.get
    val humanReview = TaskTransitions.submitForHumanReview(synthesis).toOption.get
    assertEquals(humanReview.status, TaskStatus.HumanReview)
    val approved = TaskTransitions.decide(humanReview, approved = true).toOption.get
    assertEquals(approved.status, TaskStatus.Approved)

  test("rejects invalid state transitions"):
    assert(TaskTransitions.beginExecution(task()).isLeft)
