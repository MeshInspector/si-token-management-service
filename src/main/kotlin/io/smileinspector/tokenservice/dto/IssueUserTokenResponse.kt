package io.smileinspector.tokenservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class IssueUserTokenResponse(
    val token: String,
    val expireAt: Long?
)
