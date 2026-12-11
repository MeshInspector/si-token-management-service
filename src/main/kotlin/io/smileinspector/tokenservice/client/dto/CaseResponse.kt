package io.smileinspector.tokenservice.client.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.time.Instant
import java.util.UUID

@Serdeable
@Introspected
data class CaseResponse(
    val code: String,
    val doctorFirstName: String?,
    val doctorLastName: String?,
    val patientFirstName: String?,
    val patientLastName: String?,
    val externalId: String?,
    val description: String?,
    val caseName: String?,
    val status: String?,
    val approvalStatus: String?,
    val caseType: String?,
    val isLocked: Boolean?,
    val lockedByUid: UUID?,
    val lockedAt: Instant?,
    val isSyncing: Boolean?,
    val syncStartedByUid: UUID?,
    val syncStartedAt: Instant?,
    val accountUid: UUID,
    val accountName: String?,
    val createdAt: Instant?,
    val updatedAt: Instant?,
)

typealias Case = CaseResponse