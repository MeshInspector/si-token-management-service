package io.smileinspector.tokenservice.dto

import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.tokenservice.repository.dto.PublicTokenItem
import java.util.UUID

@Serdeable
data class CaseTokenClaimsResponse(
    val accountUid: UUID,
    val permissions: List<String>,
    val caseCode: String,
    val userUid: UUID?,
    val filePaths: List<String>?,
    val tokenId: String,
    val token: String,
    val region: String?
) {
    companion object {
        fun from(token: PublicTokenItem) = CaseTokenClaimsResponse(
            accountUid = token.accountUid,
            permissions = token.permissionsAllowed,
            caseCode = token.caseCode ?: throw IllegalStateException("Code cannot be null for case token"),
            filePaths = token.filePaths,
            userUid = token.userUid,
            tokenId = token.tokenId ?: throw IllegalStateException("Token ID cannot be null for case token"),
            token = token.token,
            region = token.region
        )
    }
}
