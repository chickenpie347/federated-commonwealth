package commonwealth

import java.time.Instant
import java.util.UUID
import munit.FunSuite
import commonwealth.domain.*
import commonwealth.governance.*

final class ParticipantAdmissionSuite extends FunSuite:
  private val now = Instant.parse("2026-12-13T10:00:00Z")
  private val id = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000010"))

  private val proposed = Participant(
    id = id,
    name = "Claude",
    provider = "Anthropic",
    modelIdentifier = None,
    configurationVersion = Some("charter-v1"),
    status = ParticipantStatus.Proposed,
    workingRoles = Vector.empty,
    capabilities = Set("research", "critical-review"),
    limitations = Vector.empty,
    governingFrameworks = Vector("anthropic-policy", "shared-workspace-constitution"),
    createdAt = now,
    admittedAt = None
  )

  private val validEvidence = AdmissionEvidence(
    approval = Some(HumanApproval("human-steward", "approval-001", now)),
    compatibility = Some(CompatibilityAssessment(
      compatible = true,
      reviewedFrameworks = Set("anthropic-policy", "shared-workspace-constitution"),
      notes = Vector("Reviewed against applicable constraints"),
      reviewedAt = now
    ))
  )

  test("admission requires explicit human approval"):
    val evidence = validEvidence.copy(approval = None)
    assertEquals(
      ParticipantAdmission.admit(proposed, evidence),
      Left(AdmissionError.ApprovalNotGranted)
    )

  test("admission requires compatibility review of every declared framework"):
    val assessment = validEvidence.compatibility.get.copy(
      reviewedFrameworks = Set("anthropic-policy")
    )
    val evidence = validEvidence.copy(compatibility = Some(assessment))
    assertEquals(
      ParticipantAdmission.admit(proposed, evidence),
      Left(AdmissionError.CompatibilityNotVerified)
    )

  test("valid admission activates participant and records approval time"):
    val admitted = ParticipantAdmission.admit(proposed, validEvidence).toOption.get
    assertEquals(admitted.status, ParticipantStatus.Active)
    assertEquals(admitted.admittedAt, Some(now))

  test("working role cannot be attached to a different participant"):
    val other = ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000011"))
    val role = WorkingRole("Aurelian", "Critical review", other, proposed = true)
    assertEquals(
      ParticipantAdmission.registerWorkingRole(proposed, role),
      Left(AdmissionError.InvalidRole)
    )
