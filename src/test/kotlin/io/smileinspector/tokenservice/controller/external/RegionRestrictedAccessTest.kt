package io.smileinspector.tokenservice.controller.external

import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.StringSpec
import io.kotest.core.test.TestCase
import io.kotest.core.test.TestResult
import io.kotest.matchers.shouldBe
import io.micronaut.context.env.Environment
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MutableHttpRequest
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.tokenservice.auth.Permission
import io.smileinspector.tokenservice.mock.LocalStackDynamoDbFactory
import io.smileinspector.tokenservice.mock.MockSecurityFactory
import io.smileinspector.tokenservice.mock.MockUsersApiClientFactory
import io.smileinspector.tokenservice.region.RegionRestrictedAccountsProvider
import io.smileinspector.tokenservice.repository.ApiKeyStorage
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import java.util.UUID

@MicronautTest(transactional = false, environments = [Environment.TEST])
class RegionRestrictedAccessTest(
    @param:Client("/") val client: HttpClient,
    private val apiKeyStorage: ApiKeyStorage,
    private val regionRestrictedAccountsProvider: RegionRestrictedAccountsProvider,
) : StringSpec() {

    companion object {
        val OWN_ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000002")
        val US_ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-0000000000a5")
        val OTHER_ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-0000000000b7")
        val US_USER_UID: UUID = UUID.fromString("00000000-0000-0000-0000-0000000000c1")
        val OTHER_USER_UID: UUID = UUID.fromString("00000000-0000-0000-0000-0000000000c2")
    }

    override suspend fun beforeSpec(spec: Spec) {
        LocalStackDynamoDbFactory.createTables()
    }

    override suspend fun beforeTest(testCase: TestCase) {
        LocalStackDynamoDbFactory.clearApiKeysTable()
        LocalStackDynamoDbFactory.clearPublicTokensTable()
        MockUsersApiClientFactory.resetRegionRestriction()
        MockUsersApiClientFactory.regionRestrictedAccountUids = listOf(US_ACCOUNT_UID, OWN_ACCOUNT_UID)
        MockUsersApiClientFactory.userAccountUids = mapOf(US_USER_UID to US_ACCOUNT_UID, OTHER_USER_UID to OTHER_ACCOUNT_UID)
        MockSecurityFactory.currentRoles = setOf(Permission.ROOT_ADMIN)
        MockSecurityFactory.regionRestricted = true
        regionRestrictedAccountsProvider.invalidateAll()
    }

    override suspend fun afterTest(testCase: TestCase, result: TestResult) {
        MockSecurityFactory.currentRoles = MockSecurityFactory.DEFAULT_ROLES
        MockSecurityFactory.regionRestricted = false
        MockUsersApiClientFactory.resetRegionRestriction()
        regionRestrictedAccountsProvider.invalidateAll()
    }

    private fun statusOf(request: MutableHttpRequest<*>): HttpStatus =
        try {
            client.toBlocking().exchange(request, String::class.java).status
        } catch (e: HttpClientResponseException) {
            e.status
        }

    private suspend fun saveKey(accountUid: UUID): ApiKeyItem =
        ApiKeyItem(
            apiKey = "key-${UUID.randomUUID()}",
            apiKeyId = "AK${UUID.randomUUID().toString().replace("-", "")}",
            accountUid = accountUid,
            createdByUid = UUID.randomUUID(),
        ).also { apiKeyStorage.save(it) }

    private fun issueUserToken(userUid: UUID) =
        HttpRequest.POST("/v1/tokens/users/$userUid", mapOf("apiKey" to "unused"))

    init {
        "restricted root admin cannot issue api keys or user tokens for a restricted account" {
            statusOf(HttpRequest.POST("/v1/api-keys/by-account/$US_ACCOUNT_UID", emptyMap<String, Any>())) shouldBe HttpStatus.FORBIDDEN
            statusOf(issueUserToken(US_USER_UID)) shouldBe HttpStatus.FORBIDDEN
        }

        "restricted root admin cannot list or touch keys and tokens of a restricted account" {
            val usKey = saveKey(US_ACCOUNT_UID)

            statusOf(HttpRequest.GET<Any>("/v1/api-keys/by-account/$US_ACCOUNT_UID")) shouldBe HttpStatus.FORBIDDEN
            statusOf(HttpRequest.GET<Any>("/v1/tokens/by-account/$US_ACCOUNT_UID")) shouldBe HttpStatus.FORBIDDEN
            statusOf(HttpRequest.GET<Any>("/v1/api-keys/by-id/${usKey.apiKeyId}")) shouldBe HttpStatus.NOT_FOUND
            statusOf(HttpRequest.DELETE<Any>("/v1/api-keys/by-id/${usKey.apiKeyId}")) shouldBe HttpStatus.NOT_FOUND
            apiKeyStorage.findByApiKeyId(usKey.apiKeyId) shouldBe usKey
        }

        "restricted root admin keeps root access to other accounts and to its own account" {
            statusOf(HttpRequest.POST("/v1/api-keys/by-account/$OTHER_ACCOUNT_UID", emptyMap<String, Any>())) shouldBe HttpStatus.CREATED
            statusOf(HttpRequest.POST("/v1/api-keys/by-account/$OWN_ACCOUNT_UID", emptyMap<String, Any>())) shouldBe HttpStatus.CREATED
            statusOf(issueUserToken(OTHER_USER_UID)) shouldBe HttpStatus.CREATED
            statusOf(HttpRequest.GET<Any>("/v1/api-keys/by-id/${saveKey(OTHER_ACCOUNT_UID).apiKeyId}")) shouldBe HttpStatus.OK
        }

        "restricted root admin is denied when the restricted accounts cannot be loaded" {
            MockUsersApiClientFactory.regionRestrictedAccountsFailure = IllegalStateException("UMS down")

            statusOf(HttpRequest.POST("/v1/api-keys/by-account/$OTHER_ACCOUNT_UID", emptyMap<String, Any>())) shouldBe HttpStatus.FORBIDDEN
        }

        "unrestricted root admin reaches restricted accounts without asking for them" {
            MockSecurityFactory.regionRestricted = false

            statusOf(HttpRequest.POST("/v1/api-keys/by-account/$US_ACCOUNT_UID", emptyMap<String, Any>())) shouldBe HttpStatus.CREATED
            statusOf(issueUserToken(US_USER_UID)) shouldBe HttpStatus.CREATED
            MockUsersApiClientFactory.regionRestrictedAccountsCalls shouldBe 0
        }

        "the flag does not affect a non-root caller" {
            MockSecurityFactory.currentRoles = MockSecurityFactory.DEFAULT_ROLES

            statusOf(HttpRequest.POST("/v1/api-keys", emptyMap<String, Any>())) shouldBe HttpStatus.CREATED
            MockUsersApiClientFactory.regionRestrictedAccountsCalls shouldBe 0
        }
    }
}
