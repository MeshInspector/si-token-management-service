package io.smileinspector.tokenservice.client.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
@Introspected
data class CreateApiIntegrationRequest(
    val name: String? = null
)

@Serdeable
@Introspected
data class ApiIntegrationDto(
    val userUid: UUID,
    val accountUid: UUID,
    val roleUid: UUID,
    val roleName: String,
    val name: String,
    val email: String,
)
