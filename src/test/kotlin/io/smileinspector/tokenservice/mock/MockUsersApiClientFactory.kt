package io.smileinspector.tokenservice.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.micronaut.http.HttpResponse
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.mockk.coEvery
import io.mockk.mockk
import io.smileinspector.tokenservice.client.UmsInternalClient
import io.smileinspector.tokenservice.client.UsersApiClient
import io.smileinspector.tokenservice.client.dto.ApiIntegrationDto
import io.smileinspector.tokenservice.client.dto.PermissionsResponse
import io.smileinspector.tokenservice.client.dto.RegionRestrictedAccountsDto
import io.smileinspector.tokenservice.client.dto.UserDto
import jakarta.inject.Singleton
import java.util.UUID

@Factory
class MockUsersApiClientFactory {

    companion object {
        val SERVICE_USER_UID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000009")
        val SERVICE_USER_PERMISSIONS = listOf("cms_cases_read", "cms_cases_write", "allow_open_case")
        val SERVICE_USER_ROLE_UID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000000a")
        val ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000002")

        @Volatile
        var serviceUserPresent: Boolean = true

        @Volatile
        var currentUserPermissions: List<String> = emptyList()

        @Volatile
        var regionRestrictedAccountUids: List<UUID> = emptyList()

        @Volatile
        var regionRestrictedAccountsFailure: Throwable? = null

        @Volatile
        var regionRestrictedAccountsCalls: Int = 0

        @Volatile
        var userAccountUids: Map<UUID, UUID> = emptyMap()

        fun resetRegionRestriction() {
            regionRestrictedAccountUids = emptyList()
            regionRestrictedAccountsFailure = null
            regionRestrictedAccountsCalls = 0
            userAccountUids = emptyMap()
        }
    }

    @Singleton
    @Replaces(UsersApiClient::class)
    fun mockUsersApiClient(): UsersApiClient {
        return mockk<UsersApiClient> {
            coEvery { getUserByUid(any()) } answers {
                val uid = firstArg<UUID>()
                HttpResponse.ok(
                    UserDto(
                        uid = uid,
                        firstName = "Test",
                        lastName = "User",
                        email = "test@example.com",
                        username = "test-user",
                        accountUid = userAccountUids[uid] ?: ACCOUNT_UID,
                        accountName = "Test Account",
                    )
                )
            }
            coEvery { fetchUserPermissions(any()) } answers {
                val userUid = firstArg<UUID>()
                HttpResponse.ok(
                    PermissionsResponse(
                        userUid = userUid,
                        userEmail = "test@example.com",
                        disabled = false,
                        username = "test-user",
                        accountUid = userAccountUids[userUid] ?: ACCOUNT_UID,
                        accountName = "Test Account",
                        permissions = emptyList()
                    )
                )
            }
            coEvery { createApiIntegration(any()) } answers {
                HttpResponse.created(
                    ApiIntegrationDto(
                        userUid = SERVICE_USER_UID,
                        accountUid = ACCOUNT_UID,
                        roleUid = SERVICE_USER_ROLE_UID,
                        roleName = "Service User",
                        name = "Test Integration",
                        email = "api-integration-$SERVICE_USER_UID@service.local",
                    )
                )
            }
            coEvery { createApiIntegrationForAccount(any(), any()) } answers {
                HttpResponse.created(
                    ApiIntegrationDto(
                        userUid = SERVICE_USER_UID,
                        accountUid = firstArg<UUID>(),
                        roleUid = SERVICE_USER_ROLE_UID,
                        roleName = "Service User",
                        name = "Test Integration",
                        email = "api-integration-$SERVICE_USER_UID@service.local",
                    )
                )
            }
            coEvery { getRegionRestrictedAccounts() } answers {
                regionRestrictedAccountsCalls++
                regionRestrictedAccountsFailure?.let { throw it }
                HttpResponse.ok(RegionRestrictedAccountsDto(regionRestrictedAccountUids))
            }
            coEvery { fetchCurrentUserPermissions(any()) } answers {
                HttpResponse.ok(
                    PermissionsResponse(
                        userUid = UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        userEmail = "test@example.com",
                        disabled = false,
                        username = "test-user",
                        accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002"),
                        accountName = "Test Account",
                        permissions = currentUserPermissions.map {
                            PermissionsResponse.Permission(UUID.randomUUID(), it)
                        }
                    )
                )
            }
        }
    }

    @Singleton
    @Replaces(UmsInternalClient::class)
    fun mockUmsInternalClient(): UmsInternalClient {
        return mockk<UmsInternalClient> {
            coEvery { fetchServiceUser(any(), any()) } answers {
                if (!serviceUserPresent) {
                    throw HttpClientResponseException("Not Found", HttpResponse.notFound<Any>())
                }
                HttpResponse.ok(
                    PermissionsResponse(
                        userUid = SERVICE_USER_UID,
                        userEmail = "api-integration@service.local",
                        disabled = false,
                        username = SERVICE_USER_UID.toString(),
                        accountUid = ACCOUNT_UID,
                        accountName = "Test Account",
                        permissions = SERVICE_USER_PERMISSIONS.map {
                            PermissionsResponse.Permission(UUID.randomUUID(), it)
                        }
                    )
                )
            }
        }
    }
}
