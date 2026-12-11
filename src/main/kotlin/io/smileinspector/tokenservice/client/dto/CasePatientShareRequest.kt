package io.smileinspector.tokenservice.client.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable

@Serdeable
@Introspected
data class CasePatientShareRequest(
    val ref: String,
    val filePaths: List<String> = emptyList(),
    val revisionUid: String? = null,
    val revisionName: String? = null,
    val expireAt: Long? = null,
)
