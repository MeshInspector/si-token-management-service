package io.smileinspector.tokenservice.repository.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
@Introspected
data class ApiKeyItem(
    val apiKey: String,
    val apiKeyId: String,
    val accountUid: UUID,
    val createdByUid: UUID,
    val createdAt: Long = System.currentTimeMillis(),
    val expireAt: Long? = null,
    val name: String? = null
)
