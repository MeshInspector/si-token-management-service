package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotBlank

@Serdeable
@Introspected
data class DeleteTokenRequest(
    @field:NotBlank
    val token: String
)
