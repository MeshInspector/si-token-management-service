package io.smileinspector.tokenservice.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.micronaut.security.authentication.Authentication
import io.micronaut.security.utils.SecurityService
import io.mockk.every
import io.mockk.mockk
import io.smileinspector.tokenservice.auth.Permission
import jakarta.inject.Singleton
import java.util.Optional
import java.util.UUID

@Factory
class MockSecurityFactory {

    companion object {
        val DEFAULT_ROLES = setOf(Permission.ACCOUNT_ADMIN, Permission.CASES_WRITE, Permission.CASES_READ)

        @Volatile
        var currentRoles: Set<String> = DEFAULT_ROLES

        @Volatile
        var regionRestricted: Boolean = false
    }

    @Singleton
    @Replaces(SecurityService::class)
    fun mockSecurityService(): SecurityService {
        val auth = mockk<Authentication>(relaxed = true) {
            every { name } returns "test-user"
            every { attributes } answers {
                mapOf(
                    "userUid" to UUID.fromString("00000000-0000-0000-0000-000000000001"),
                    "accountUid" to UUID.fromString("00000000-0000-0000-0000-000000000002"),
                    "accountName" to "Test Account",
                    "rawToken" to "pt-CLAIMSTEST",
                    "regionRestrictedAccess" to regionRestricted,
                )
            }
            every { roles } answers { currentRoles }
        }

        return mockk<SecurityService> {
            every { authentication } returns Optional.of(auth)
        }
    }
}