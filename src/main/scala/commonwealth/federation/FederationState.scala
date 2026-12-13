package commonwealth.federation

import java.time.Instant
import commonwealth.domain.*

/** Immutable prototype state. Persistence will be introduced behind repository
  * interfaces in a subsequent increment.
  */
final case class FederationState(
    participants: Map[ParticipantId, Participant],
    councils: Map[CouncilId, Council],
    events: Vector[FederationEvent]
)

enum FederationEventType:
  case ParticipantProposed
  case ParticipantAdmitted
  case ParticipantSuspended
  case WorkingRoleRegistered
  case CouncilCreated
  case CouncilMemberAdded
  case CouncilMemberRemoved

final case class FederationEvent(
    sequence: Long,
    eventType: FederationEventType,
    aggregateId: String,
    actor: String,
    occurredAt: Instant,
    details: Map[String, String]
)

object FederationState:
  val empty: FederationState =
    FederationState(Map.empty, Map.empty, Vector.empty)

  def appendEvent(
      state: FederationState,
      eventType: FederationEventType,
      aggregateId: String,
      actor: String,
      occurredAt: Instant,
      details: Map[String, String] = Map.empty
  ): FederationState =
    val event = FederationEvent(
      sequence = state.events.size.toLong + 1L,
      eventType = eventType,
      aggregateId = aggregateId,
      actor = actor,
      occurredAt = occurredAt,
      details = details
    )
    state.copy(events = state.events :+ event)
