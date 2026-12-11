package io.smileinspector.tokenservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class CaseTokenResponse(
    val token: String,
    val tokenId: String
)