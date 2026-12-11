package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotBlank

const val MAX_INTEGRATION_TOKEN_TTL_SECONDS = 7_200L

@Serdeable
@Introspected
data class IssueTokenRequest(
    @field:NotBlank
    val apiKey: String,
    val permissions: List<String> = emptyList(),
    val caseCode: String? = null,
    val filePaths: List<String> = emptyList(),
    val ttlSeconds: Long? = null,
)
