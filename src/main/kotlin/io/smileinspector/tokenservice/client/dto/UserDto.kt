package io.smileinspector.tokenservice.client.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
@Introspected
data class UserDto(
    val firstName: String,
    val lastName: String,
    val email: String,
    val username: String,
    val disabled: Boolean = false,
    val systemUser: Boolean = false,
    val uid: UUID? = null,
    val accountUid: UUID? = null,
    val accountName: String? = null,
    val roleUids: List<UUID> = emptyList(),
)