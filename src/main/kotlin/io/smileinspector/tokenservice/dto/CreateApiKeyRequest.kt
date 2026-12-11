package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.Size

@Serdeable
@Introspected
data class CreateApiKeyRequest(
    @field:Size(max = 255)
    val name: String? = null,
    val expireAt: Long? = null
)
