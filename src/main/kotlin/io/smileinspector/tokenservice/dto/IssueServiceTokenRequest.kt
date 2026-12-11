package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotNull
import java.util.UUID

const val MAX_SERVICE_TOKEN_TTL_SECONDS = 3600L

@Serdeable
@Introspected
data class IssueServiceTokenRequest(
    @field:NotNull val accountUid: UUID,
    @field:NotNull val userUid: UUID,
    val permissions: List<String> = emptyList(),
    val ttlSeconds: Long
)
