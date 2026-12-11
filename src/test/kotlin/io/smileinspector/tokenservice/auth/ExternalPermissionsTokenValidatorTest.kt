package io.smileinspector.tokenservice.auth

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.smileinspector.tokenservice.client.dto.PermissionsResponse
import io.smileinspector.tokenservice.service.REGION_RESTRICTED_ACCESS_ATTR
import io.smileinspector.tokenservice.service.UsersService
import io.smileinspector.tokenservice.controller.internal.HEALTH_CHECK_PATH
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactive.awaitFirst
import java.util.UUID

class ExternalPermissionsTokenValidatorTest : StringSpec({

    val usersService = mockk<UsersService>()
    val validator = ExternalPermissionsTokenValidator(usersService)

    beforeTest {
        coEvery { usersService.getCurrentUserInfo(any()) } throws RuntimeException("users-api is down")
    }

    "does not resolve permissions for the health check" {
        val authentications = validator.validateToken("pt-probe", HttpRequest.GET<Any>(HEALTH_CHECK_PATH)).asFlow().toList()

        authentications.shouldBeEmpty()
        coVerify(exactly = 0) { usersService.getCurrentUserInfo(any()) }
    }

    "resolves permissions for any other path" {
        validator.validateToken("pt-probe", HttpRequest.GET<Any>("$HEALTH_CHECK_PATH/other")).asFlow().toList()

        coVerify(exactly = 1) { usersService.getCurrentUserInfo("Bearer pt-probe") }
    }

    "puts the region restricted access flag into the authentication attributes" {
        fun permissions(regionRestrictedAccess: Boolean) = PermissionsResponse(
            userUid = UUID.randomUUID(),
            userEmail = "staff@example.com",
            disabled = false,
            username = "staff",
            accountUid = UUID.randomUUID(),
            accountName = "Staff",
            permissions = emptyList(),
            regionRestrictedAccess = regionRestrictedAccess,
        )
        coEvery { usersService.getCurrentUserInfo("Bearer restricted") } returns permissions(true)
        coEvery { usersService.getCurrentUserInfo("Bearer plain") } returns permissions(false)

        validator.validateToken("restricted", HttpRequest.GET<Any>("/v1/api-keys")).awaitFirst()
            .attributes[REGION_RESTRICTED_ACCESS_ATTR] shouldBe true
        validator.validateToken("plain", HttpRequest.GET<Any>("/v1/api-keys")).awaitFirst()
            .attributes[REGION_RESTRICTED_ACCESS_ATTR] shouldBe false
    }
})
