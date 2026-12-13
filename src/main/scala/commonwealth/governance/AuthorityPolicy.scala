package commonwealth.governance

import java.time.Instant
import commonwealth.domain.*

sealed trait AuthorisationResult
object AuthorisationResult:
  case object Allowed extends AuthorisationResult
  final case class Denied(reason: String) extends AuthorisationResult

object AuthorityPolicy:
  import AuthorisationResult.*

  private val humanReserved = Set(
    Authority.ApproveGovernance,
    Authority.ApproveProject
  )

  def authorise(
      participant: Participant,
      grant: Option[PermissionGrant],
      requested: Authority,
      resource: String,
      humanApprovalPresent: Boolean,
      now: Instant
  ): AuthorisationResult =
    if participant.status != ParticipantStatus.Active then
      Denied("Participant is not active")
    else if humanReserved.contains(requested) then
      Denied("Authority is reserved for the human steward")
    else if requested == Authority.ExecuteExternal && !humanApprovalPresent then
      Denied("Explicit human approval is required for external actions")
    else
      grant match
        case None => Denied("No delegated permission")
        case Some(permission) if permission.participantId != participant.id =>
          Denied("Permission belongs to another participant")
        case Some(permission) if permission.authority != requested =>
          Denied("Authority mismatch")
        case Some(permission) if !permission.resourceScope.contains(resource) =>
          Denied("Resource is outside the permission scope")
        case Some(permission) if permission.expiresAt.exists(_.isBefore(now)) =>
          Denied("Permission has expired")
        case Some(_) => Allowed
