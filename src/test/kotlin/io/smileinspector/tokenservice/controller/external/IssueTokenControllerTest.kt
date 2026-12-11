package io.smileinspector.tokenservice.controller.external

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.StringSpec
import io.kotest.core.test.TestCase
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import io.micronaut.context.env.Environment
import io.micronaut.core.type.Argument
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.tokenservice.mock.LocalStackDynamoDbFactory
import io.smileinspector.tokenservice.mock.MockUsersApiClientFactory
import io.smileinspector.tokenservice.service.MAX_USER_TOKENS_PER_ACCOUNT
import java.time.Instant

@MicronautTest(transactional = false, environments = [Environment.TEST])
class IssueTokenControllerTest(
    @param:Client("/") val client: HttpClient
) : StringSpec() {

    companion object {
        const val INTEGRATION_TOKEN_TTL_MS = 300_000L
        const val TTL_TOLERANCE_MS = 30_000L
    }

    override suspend fun beforeSpec(spec: Spec) {
        LocalStackDynamoDbFactory.createTables()
    }

    override suspend fun beforeTest(testCase: TestCase) {
        LocalStackDynamoDbFactory.clearApiKeysTable()
        LocalStackDynamoDbFactory.clearPublicTokensTable()
    }

    private fun createApiKey(body: Map<String, Any> = emptyMap()) =
        client.toBlocking().exchange(
            HttpRequest.POST("/v1/api-keys", body),
            Argument.mapOf(String::class.java, Any::class.java)
        ).body()!!

    private fun issueToken(body: Map<String, Any?>) =
        client.toBlocking().exchange(
            HttpRequest.POST("/v1/tokens/issue", body),
            Argument.mapOf(String::class.java, Any::class.java)
        )

    init {
        "POST /v1/tokens/issue returns a public token for the requested subset of permissions" {
            val apiKey = createApiKey()["apiKey"] as String

            val response = issueToken(
                mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read"), "caseCode" to "CASE-1")
            )

            response.status shouldBe HttpStatus.CREATED
            val body = response.body()!!
            (body["token"] as String) shouldStartWith "pt-"
            (body["permissionsAllowed"] as List<*>) shouldContainExactlyInAnyOrder listOf("cms_cases_read")
            body["caseCode"] shouldBe "CASE-1"
            body["serviceUserUid"] shouldBe MockUsersApiClientFactory.SERVICE_USER_UID.toString()
        }

        "POST /v1/tokens/issue expires the token after the five minute integration ttl" {
            val apiKey = createApiKey()["apiKey"] as String
            val before = System.currentTimeMillis()

            val body = issueToken(mapOf("apiKey" to apiKey)).body()!!

            val expireAt = (body["expireAt"] as Number).toLong()
            expireAt shouldBeGreaterThan before + INTEGRATION_TOKEN_TTL_MS - TTL_TOLERANCE_MS
            expireAt shouldBeLessThan System.currentTimeMillis() + INTEGRATION_TOKEN_TTL_MS + TTL_TOLERANCE_MS
            Instant.parse(body["expiryDate"] as String).toEpochMilli() shouldBe expireAt
        }

        "POST /v1/tokens/issue expires the token after the requested ttl" {
            val apiKey = createApiKey()["apiKey"] as String
            val before = System.currentTimeMillis()

            val body = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1", "ttlSeconds" to 7_200)).body()!!

            val expireAt = (body["expireAt"] as Number).toLong()
            expireAt shouldBeGreaterThan before + 7_200_000L - TTL_TOLERANCE_MS
            expireAt shouldBeLessThan System.currentTimeMillis() + 7_200_000L + TTL_TOLERANCE_MS
        }

        "POST /v1/tokens/issue rejects a ttl beyond two hours" {
            val apiKey = createApiKey()["apiKey"] as String

            val exception = shouldThrow<HttpClientResponseException> {
                issueToken(mapOf("apiKey" to apiKey, "ttlSeconds" to 7_201))
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
        }

        "POST /v1/tokens/issue mints a separate token when the ttl differs and reuses it when it matches" {
            val apiKey = createApiKey()["apiKey"] as String

            val short = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1")).body()!!
            val long = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1", "ttlSeconds" to 3600)).body()!!
            val longAgain = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1", "ttlSeconds" to 3600)).body()!!

            long["token"] shouldNotBe short["token"]
            longAgain["token"] shouldBe long["token"]
        }

        "POST /v1/tokens/issue reuses a live token instead of minting a new one on every call" {
            val apiKey = createApiKey()["apiKey"] as String

            val first = issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read"))).body()!!
            val second = issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read"))).body()!!

            second["token"] shouldBe first["token"]
            second["tokenId"] shouldBe first["tokenId"]
        }

        "POST /v1/tokens/issue mints a separate token when the requested permissions differ" {
            val apiKey = createApiKey()["apiKey"] as String

            val first = issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read"))).body()!!
            val second = issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_write"))).body()!!

            second["token"] shouldNotBe first["token"]
        }

        "POST /v1/tokens/issue mints a separate token when the case code differs" {
            val apiKey = createApiKey()["apiKey"] as String

            val first = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1")).body()!!
            val second = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-2")).body()!!

            second["token"] shouldNotBe first["token"]
        }

        "POST /v1/tokens/issue restricts the token to the requested files of the case" {
            val apiKey = createApiKey()["apiKey"] as String

            val body = issueToken(
                mapOf("apiKey" to apiKey, "caseCode" to "CASE-1", "filePaths" to listOf("scans/upper.stl", "scans/lower.stl"))
            ).body()!!

            body["caseCode"] shouldBe "CASE-1"
            (body["filePaths"] as List<*>) shouldContainExactlyInAnyOrder listOf("scans/upper.stl", "scans/lower.stl")
        }

        "POST /v1/tokens/issue mints a separate token when the file paths differ" {
            val apiKey = createApiKey()["apiKey"] as String

            val first = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1", "filePaths" to listOf("a.stl"))).body()!!
            val second = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1", "filePaths" to listOf("b.stl"))).body()!!
            val third = issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-1", "filePaths" to listOf("a.stl"))).body()!!

            second["token"] shouldNotBe first["token"]
            third["token"] shouldBe first["token"]
        }

        "POST /v1/tokens/issue rejects file paths without a case code" {
            val apiKey = createApiKey()["apiKey"] as String

            val exception = shouldThrow<HttpClientResponseException> {
                issueToken(mapOf("apiKey" to apiKey, "filePaths" to listOf("a.stl")))
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
        }

        "POST /v1/tokens/issue answers 429 once the account runs out of live tokens" {
            val apiKey = createApiKey()["apiKey"] as String
            repeat(MAX_USER_TOKENS_PER_ACCOUNT) {
                issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-$it"))
            }

            val exception = shouldThrow<HttpClientResponseException> {
                issueToken(mapOf("apiKey" to apiKey, "caseCode" to "CASE-OVERFLOW"))
            }

            exception.status shouldBe HttpStatus.TOO_MANY_REQUESTS
        }

        "POST /v1/tokens/issue without permissions grants every permission of the service user" {
            val apiKey = createApiKey()["apiKey"] as String

            val body = issueToken(mapOf("apiKey" to apiKey)).body()!!

            (body["permissionsAllowed"] as List<*>) shouldContainExactlyInAnyOrder
                MockUsersApiClientFactory.SERVICE_USER_PERMISSIONS
        }

        "POST /v1/tokens/issue rejects a permission the service user does not have" {
            val apiKey = createApiKey()["apiKey"] as String

            val exception = shouldThrow<HttpClientResponseException> {
                issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read", "root_admin")))
            }

            exception.status shouldBe HttpStatus.FORBIDDEN
        }

        "POST /v1/tokens/issue rejects an unknown api key" {
            val exception = shouldThrow<HttpClientResponseException> {
                issueToken(mapOf("apiKey" to "key-DOESNOTEXIST", "permissions" to listOf("cms_cases_read")))
            }

            exception.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "POST /v1/tokens/issue rejects an expired api key" {
            val apiKey = createApiKey(
                mapOf("expireAt" to System.currentTimeMillis() - 1_000)
            )["apiKey"] as String

            val exception = shouldThrow<HttpClientResponseException> {
                issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read")))
            }

            exception.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "POST /v1/tokens/issue rejects a deleted api key" {
            val created = createApiKey()
            val apiKey = created["apiKey"] as String
            val apiKeyId = created["apiKeyId"] as String

            client.toBlocking().exchange(
                HttpRequest.DELETE<Any>("/v1/api-keys/by-id/$apiKeyId"),
                Unit::class.java
            ).status shouldBe HttpStatus.NO_CONTENT

            val exception = shouldThrow<HttpClientResponseException> {
                issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read")))
            }

            exception.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "POST /v1/tokens/issue fails when the account has no service user" {
            val apiKey = createApiKey()["apiKey"] as String
            MockUsersApiClientFactory.serviceUserPresent = false

            try {
                val exception = shouldThrow<HttpClientResponseException> {
                    issueToken(mapOf("apiKey" to apiKey, "permissions" to listOf("cms_cases_read")))
                }
                exception.status shouldBe HttpStatus.NOT_FOUND
            } finally {
                MockUsersApiClientFactory.serviceUserPresent = true
            }
        }
    }
}
