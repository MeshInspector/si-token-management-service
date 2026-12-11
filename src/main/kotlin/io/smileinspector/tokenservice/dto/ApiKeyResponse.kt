package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import java.util.UUID

@Serdeable
@Introspected
data class ApiKeyResponse(
    val apiKey: String,
    val apiKeyId: String,
    val accountUid: UUID,
    val createdByUid: UUID,
    val createdAt: Long,
    val expireAt: Long? = null,
    val name: String? = null
) {
    companion object {
        fun from(item: ApiKeyItem) = ApiKeyResponse(
            apiKey = item.apiKey,
            apiKeyId = item.apiKeyId,
            accountUid = item.accountUid,
            createdByUid = item.createdByUid,
            createdAt = item.createdAt,
            expireAt = item.expireAt,
            name = item.name
        )
    }
}
