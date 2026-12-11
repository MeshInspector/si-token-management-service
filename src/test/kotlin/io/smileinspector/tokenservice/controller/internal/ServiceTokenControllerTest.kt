package io.smileinspector.tokenservice.controller.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.micronaut.context.env.Environment
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.tokenservice.dto.IssueUserTokenResponse
import io.smileinspector.tokenservice.mock.LocalStackDynamoDbFactory
import io.smileinspector.tokenservice.repository.PublicTokenStorage
import java.util.UUID

private const val SECRET = "test-service-token-secret"

@MicronautTest(transactional = false, environments = [Environment.TEST])
class ServiceTokenControllerTest(
    @param:Client("/") val client: HttpClient,
    private val publicTokenStorage: PublicTokenStorage,
) : StringSpec() {

    private val accountUid = UUID.randomUUID()
    private val userUid = UUID.randomUUID()

    override suspend fun beforeSpec(spec: Spec) {
        LocalStackDynamoDbFactory.createTables()
    }

    private fun issue(body: Map<String, Any?>, secret: String? = SECRET) = client.toBlocking().exchange(
        HttpRequest.POST("/v1/tokens/service", body).apply { if (secret != null) header("Authorization", secret) },
        IssueUserTokenResponse::class.java
    )

    private fun request(ttlSeconds: Long = 300, permissions: List<String> = emptyList()) = mapOf(
        "accountUid" to accountUid.toString(),
        "userUid" to userUid.toString(),
        "permissions" to permissions,
        "ttlSeconds" to ttlSeconds,
    )

    init {
        "issues a token of the named user and account, with the asked permissions and lifetime" {
            val before = System.currentTimeMillis()

            val response = issue(request(permissions = listOf("cases_read")))

            response.status shouldBe HttpStatus.CREATED
            val body = response.body()!!
            body.token shouldStartWith "pt-"
            body.expireAt.shouldNotBeNull() shouldBeInRange (before + 300_000)..(System.currentTimeMillis() + 300_000)

            val stored = publicTokenStorage.findByToken(body.token).shouldNotBeNull()
            stored.accountUid shouldBe accountUid
            stored.userUid shouldBe userUid
            stored.createdByUid shouldBe userUid
            stored.permissionsAllowed shouldBe listOf("cases_read")
        }

        "refuses a call without the secret or with another one" {
            listOf(null, "wrong-secret").forEach { secret ->
                shouldThrow<HttpClientResponseException> { issue(request(), secret) }
                    .status shouldBe HttpStatus.UNAUTHORIZED
            }
        }

        "refuses a lifetime out of 1 second to 1 hour" {
            listOf(0L, 3601L).forEach { ttl ->
                shouldThrow<HttpClientResponseException> { issue(request(ttlSeconds = ttl)) }
                    .status shouldBe HttpStatus.BAD_REQUEST
            }
        }
    }
}
