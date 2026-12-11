package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.tokenservice.repository.dto.PublicTokenItem
import java.time.Instant
import java.util.UUID

@Serdeable
@Introspected
data class IssueTokenResponse(
    val token: String,
    val tokenId: String?,
    val accountUid: UUID,
    val serviceUserUid: UUID?,
    val caseCode: String?,
    val filePaths: List<String>,
    val permissionsAllowed: List<String>,
    val expireAt: Long?,
    val expiryDate: String?,
) {
    companion object {
        fun from(item: PublicTokenItem) = IssueTokenResponse(
            token = item.token,
            tokenId = item.tokenId,
            accountUid = item.accountUid,
            serviceUserUid = item.userUid,
            caseCode = item.caseCode,
            filePaths = item.filePaths.orEmpty(),
            permissionsAllowed = item.permissionsAllowed,
            expireAt = item.expireAt,
            expiryDate = item.expireAt?.let { Instant.ofEpochMilli(it).toString() },
        )
    }
}
