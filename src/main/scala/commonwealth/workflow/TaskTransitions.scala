package commonwealth.workflow

import commonwealth.domain.*

sealed trait TransitionError:
  def message: String

object TransitionError:
  final case class InvalidState(message: String) extends TransitionError
  final case class MissingRequirement(message: String) extends TransitionError

object TaskTransitions:
  import TaskStatus.*
  import TransitionError.*

  def submit(task: Task): Either[TransitionError, Task] =
    if task.status != Draft then Left(InvalidState("Only draft tasks can be submitted"))
    else if task.mode == TaskMode.Unspecified then
      Left(MissingRequirement("Task mode must be specified"))
    else if task.assignedParticipants.isEmpty then
      Left(MissingRequirement("At least one participant must be assigned"))
    else if task.requiresHumanApproval then Right(task.copy(status = ApprovalRequired))
    else Right(task.copy(status = Ready))

  def recordHumanApproval(task: Task, approved: Boolean): Either[TransitionError, Task] =
    if task.status != ApprovalRequired then
      Left(InvalidState("Task is not awaiting human approval"))
    else if approved then Right(task.copy(status = Ready))
    else Right(task.copy(status = Rejected))

  def beginExecution(task: Task): Either[TransitionError, Task] =
    if task.status != Ready then Left(InvalidState("Task is not ready"))
    else
      task.mode match
        case TaskMode.Independent => Right(task.copy(status = IndependentReview))
        case TaskMode.Collaborative => Right(task.copy(status = CollaborativeReview))
        case TaskMode.Unspecified => Left(MissingRequirement("Task mode must be specified"))

  def beginSynthesis(task: Task): Either[TransitionError, Task] =
    if task.status != IndependentReview && task.status != CollaborativeReview then
      Left(InvalidState("Task must complete its review phase before synthesis"))
    else Right(task.copy(status = Synthesis))

  def submitForHumanReview(task: Task): Either[TransitionError, Task] =
    if task.status != Synthesis then Left(InvalidState("Task must be synthesised first"))
    else if task.externalEffect || task.requiresHumanApproval then
      Right(task.copy(status = HumanReview))
    else Right(task.copy(status = Completed))

  def decide(task: Task, approved: Boolean): Either[TransitionError, Task] =
    if task.status != HumanReview then Left(InvalidState("Task is not awaiting human review"))
    else if approved then Right(task.copy(status = Approved))
    else Right(task.copy(status = Rejected))
