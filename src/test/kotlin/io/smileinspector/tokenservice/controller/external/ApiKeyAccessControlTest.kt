package io.smileinspector.tokenservice.controller.external

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.StringSpec
import io.kotest.core.test.TestCase
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.micronaut.context.annotation.Property
import io.micronaut.context.env.Environment
import io.micronaut.core.type.Argument
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.tokenservice.auth.Permission
import io.smileinspector.tokenservice.mock.LocalStackDynamoDbFactory
import io.smileinspector.tokenservice.mock.MockUsersApiClientFactory
import java.util.UUID

/* The other specs run with micronaut.security.enabled=false, so @PermissionsAllowed is only enforced here */
@MicronautTest(transactional = false, environments = [Environment.TEST])
@Property(name = "micronaut.security.enabled", value = "true")
class ApiKeyAccessControlTest(
    @param:Client("/") val client: HttpClient
) : StringSpec() {

    companion object {
        val ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000002")
    }

    override suspend fun beforeSpec(spec: Spec) {
        LocalStackDynamoDbFactory.createTables()
    }

    override suspend fun beforeTest(testCase: TestCase) {
        LocalStackDynamoDbFactory.clearApiKeysTable()
        MockUsersApiClientFactory.currentUserPermissions = emptyList()
    }

    override suspend fun afterSpec(spec: Spec) {
        MockUsersApiClientFactory.currentUserPermissions = emptyList()
    }

    private fun callerHasPermissions(vararg permissions: String) {
        MockUsersApiClientFactory.currentUserPermissions = permissions.toList()
    }

    private fun get(path: String) = client.toBlocking().exchange(
        HttpRequest.GET<Any>(path).bearerAuth("caller-token"),
        String::class.java
    )

    private fun createKey() = client.toBlocking().exchange(
        HttpRequest.POST("/v1/api-keys", emptyMap<String, Any>()).bearerAuth("caller-token"),
        Argument.mapOf(String::class.java, Any::class.java)
    ).body()!!

    private fun issueTokenAnonymously(apiKey: String) = client.toBlocking().exchange(
        HttpRequest.POST("/v1/tokens/issue", mapOf("apiKey" to apiKey)),
        Argument.mapOf(String::class.java, Any::class.java)
    )

    init {
        "GET /v1/api-keys/by-account/{accountUid} is rejected for an account admin" {
            callerHasPermissions(Permission.ACCOUNT_ADMIN)

            val ex = shouldThrow<HttpClientResponseException> { get("/v1/api-keys/by-account/$ACCOUNT_UID") }

            ex.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "GET /v1/api-keys/by-account/{accountUid} is allowed for a root admin" {
            callerHasPermissions(Permission.ROOT_ADMIN)

            get("/v1/api-keys/by-account/$ACCOUNT_UID").status shouldBe HttpStatus.OK
        }

        "GET /v1/api-keys/by-account/current is allowed for an account admin" {
            callerHasPermissions(Permission.ACCOUNT_ADMIN)

            get("/v1/api-keys/by-account/current").status shouldBe HttpStatus.OK
        }

        "POST /v1/api-keys is rejected for a caller without account admin permissions" {
            callerHasPermissions(Permission.CASES_READ, Permission.CASES_WRITE)

            val ex = shouldThrow<HttpClientResponseException> { createKey() }

            ex.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "POST /v1/api-keys is allowed for an account admin" {
            callerHasPermissions(Permission.ACCOUNT_ADMIN)

            createKey()["apiKeyId"] as String shouldNotBe null
        }

        "POST /v1/tokens/issue is reachable without a user token, authenticated by the api key alone" {
            callerHasPermissions(Permission.ACCOUNT_ADMIN)
            val apiKey = createKey()["apiKey"] as String
            MockUsersApiClientFactory.currentUserPermissions = emptyList()

            issueTokenAnonymously(apiKey).status shouldBe HttpStatus.CREATED
        }

        "POST /v1/tokens/issue rejects an unknown api key with 401, not with an auth challenge" {
            val ex = shouldThrow<HttpClientResponseException> { issueTokenAnonymously("key-DOESNOTEXIST") }

            ex.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "GET /v1/api-keys/by-account/current is allowed for a root admin" {
            callerHasPermissions(Permission.ROOT_ADMIN)

            get("/v1/api-keys/by-account/current").status shouldBe HttpStatus.OK
        }
    }
}
