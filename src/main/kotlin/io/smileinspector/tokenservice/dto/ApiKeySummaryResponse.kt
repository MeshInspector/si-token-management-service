package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import java.util.UUID

private const val VISIBLE_SUFFIX_LENGTH = 4

@Serdeable
@Introspected
data class ApiKeySummaryResponse(
    val apiKeyId: String,
    val maskedKey: String,
    val accountUid: UUID,
    val createdByUid: UUID,
    val createdAt: Long,
    val expireAt: Long? = null,
    val name: String? = null
) {
    companion object {
        fun from(item: ApiKeyItem) = ApiKeySummaryResponse(
            apiKeyId = item.apiKeyId,
            maskedKey = mask(item.apiKey),
            accountUid = item.accountUid,
            createdByUid = item.createdByUid,
            createdAt = item.createdAt,
            expireAt = item.expireAt,
            name = item.name
        )

        private fun mask(apiKey: String) = "key-****${apiKey.takeLast(VISIBLE_SUFFIX_LENGTH)}"
    }
}
