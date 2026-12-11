package io.smileinspector.tokenservice.repository.dto

import com.fasterxml.jackson.annotation.JsonIgnore
import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
@Introspected
data class PublicTokenItem(
    val token: String,
    val accountUid: UUID,
    val caseCode: String? = null,
    val userUid: UUID? = null,
    val filePaths: List<String>? = null,
    val configUid: UUID? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val createdByUid: UUID,
    val permissionsAllowed: List<String>,
    val expireAt: Long? = null,
    @JsonIgnore val createdByRoot : Boolean = false,
    val tokenId: String? = null,
    val region: String? = null
)
