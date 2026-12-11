package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable

@Serdeable
@Introspected
data class MoveCaseTokensToRegionRequest(
    val region: String,
    val tokenIds: List<String>,
)
