package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotEmpty

@Serdeable
@Introspected
data class CreateCaseTokenRequest(
    @field:NotEmpty
    val filePaths: List<String>,
    // revisionUid is generated on clients (SI) so it can be a random string, not a UUID
    val revisionUid: String? = null,
    val revisionName: String? = null,
    val region: String? = null,
)