package io.smileinspector.tokenservice.controller.external

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.StringSpec
import io.kotest.core.test.TestCase
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.micronaut.context.env.Environment
import io.micronaut.core.type.Argument
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.tokenservice.dto.ApiKeyResponse
import io.smileinspector.tokenservice.dto.ApiKeySummaryListResponse
import io.smileinspector.tokenservice.auth.Permission
import io.smileinspector.tokenservice.mock.LocalStackDynamoDbFactory
import io.smileinspector.tokenservice.mock.MockSecurityFactory
import io.smileinspector.tokenservice.service.MAX_API_KEYS_PER_ACCOUNT
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest.builder
import java.util.UUID

@MicronautTest(transactional = false, environments = [Environment.TEST])
class ApiKeyControllerTest(
    @param:Client("/") val client: HttpClient
) : StringSpec() {

    companion object {
        val USER_UID = UUID.fromString("00000000-0000-0000-0000-000000000001")
        val ACCOUNT_UID = UUID.fromString("00000000-0000-0000-0000-000000000002")
        val OTHER_ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-0000000000ff")
    }

    override suspend fun beforeSpec(spec: Spec) {
        LocalStackDynamoDbFactory.createTables()
    }

    override suspend fun beforeTest(testCase: TestCase) {
        LocalStackDynamoDbFactory.clearApiKeysTable()
        MockSecurityFactory.currentRoles = MockSecurityFactory.DEFAULT_ROLES
    }

    override suspend fun afterSpec(spec: Spec) {
        MockSecurityFactory.currentRoles = MockSecurityFactory.DEFAULT_ROLES
    }

    private fun createKey(body: Map<String, Any> = emptyMap()) =
        client.toBlocking().exchange(
            HttpRequest.POST("/v1/api-keys", body),
            ApiKeyResponse::class.java
        )

    private fun deleteById(apiKeyId: String) =
        client.toBlocking().exchange(
            HttpRequest.DELETE<Any>("/v1/api-keys/by-id/$apiKeyId"),
            Unit::class.java
        ).status shouldBe HttpStatus.NO_CONTENT

    private fun listForCurrentAccount() =
        client.toBlocking().exchange(
            HttpRequest.GET<Any>("/v1/api-keys/by-account/current"),
            Argument.of(ApiKeySummaryListResponse::class.java)
        )

    init {
        "POST /v1/api-keys creates key and returns 201" {
            val response = createKey()

            response.status() shouldBe HttpStatus.CREATED
            response.body()!!.apiKey shouldStartWith "key-"
            response.body()!!.apiKeyId shouldStartWith "AK"
            response.body()!!.accountUid shouldBe ACCOUNT_UID
            response.body()!!.createdByUid shouldBe USER_UID
            response.body()!!.expireAt shouldBe null
        }

        "POST /v1/api-keys stores the name and returns it in the summary list" {
            createKey(mapOf("name" to "Zapier")).body()!!.name shouldBe "Zapier"

            val summaries = listForCurrentAccount().body()!!.items
            summaries shouldHaveSize 1
            summaries.first().name shouldBe "Zapier"
        }

        "POST /v1/api-keys keeps the name of every key, not just the first one" {
            createKey(mapOf("name" to "First"))
            createKey(mapOf("name" to "Second"))

            listForCurrentAccount().body()!!.items.map { it.name } shouldContainExactlyInAnyOrder
                listOf("First", "Second")
        }

        "DELETE /v1/api-keys/by-id/{apiKeyId} removes only the requested key" {
            val first = createKey().body()!!
            val second = createKey().body()!!

            deleteById(first.apiKeyId)
            listForCurrentAccount().body()!!.items.map { it.apiKeyId } shouldBe listOf(second.apiKeyId)

            deleteById(second.apiKeyId)
            listForCurrentAccount().body()!!.items.shouldBeEmpty()
        }

        "DELETE /v1/api-keys removes the key by its value" {
            val apiKey = createKey().body()!!.apiKey

            client.toBlocking().exchange(
                HttpRequest.DELETE("/v1/api-keys", mapOf("apiKey" to apiKey)),
                Unit::class.java
            ).status shouldBe HttpStatus.NO_CONTENT

            listForCurrentAccount().body()!!.items.shouldBeEmpty()
        }

        "POST /v1/api-keys with expireAt stores and returns expireAt" {
            val expireAt = System.currentTimeMillis() + 86400_000L
            val response = createKey(mapOf("expireAt" to expireAt))

            response.status() shouldBe HttpStatus.CREATED
            response.body()!!.expireAt shouldBe expireAt
        }

        "POST /v1/api-keys returns 409 when the account already has the maximum number of keys" {
            repeat(MAX_API_KEYS_PER_ACCOUNT) { createKey() }

            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.POST("/v1/api-keys", emptyMap<String, Any>()),
                    String::class.java
                )
            }

            ex.status shouldBe HttpStatus.CONFLICT
            listForCurrentAccount().body()!!.items shouldHaveSize MAX_API_KEYS_PER_ACCOUNT
        }

        "POST /v1/api-keys/by-account/{accountUid} is rejected for a non-root caller" {
            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.POST("/v1/api-keys/by-account/$OTHER_ACCOUNT_UID", emptyMap<String, Any>()),
                    String::class.java
                )
            }

            ex.status shouldBe HttpStatus.FORBIDDEN
            listForCurrentAccount().body()!!.items shouldBe emptyList()
        }

        "POST /v1/api-keys/by-account/{accountUid} issues the key for that account for a root admin" {
            MockSecurityFactory.currentRoles = setOf(Permission.ROOT_ADMIN)

            val response = client.toBlocking().exchange(
                HttpRequest.POST("/v1/api-keys/by-account/$OTHER_ACCOUNT_UID", emptyMap<String, Any>()),
                ApiKeyResponse::class.java
            )

            response.status() shouldBe HttpStatus.CREATED
            response.body()!!.accountUid shouldBe OTHER_ACCOUNT_UID
            listForCurrentAccount().body()!!.items shouldBe emptyList()
        }

        "POST /v1/api-keys/by-account/{accountUid} pointing at the caller's own account works without root" {
            val response = client.toBlocking().exchange(
                HttpRequest.POST("/v1/api-keys/by-account/$ACCOUNT_UID", emptyMap<String, Any>()),
                ApiKeyResponse::class.java
            )

            response.status() shouldBe HttpStatus.CREATED
            response.body()!!.accountUid shouldBe ACCOUNT_UID
        }

        "GET /v1/api-keys/by-id/{apiKeyId} returns key by apiKeyId" {
            val body = createKey().body()!!

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/api-keys/by-id/${body.apiKeyId}"),
                ApiKeyResponse::class.java
            )

            response.status() shouldBe HttpStatus.OK
            response.body()!!.apiKey shouldBe body.apiKey
            response.body()!!.apiKeyId shouldBe body.apiKeyId
        }

        "GET /v1/api-keys/by-id/{apiKeyId} returns 404 when apiKeyId does not exist" {
            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.GET<Any>("/v1/api-keys/by-id/AK-NONEXISTENT"),
                    String::class.java
                )
            }
            ex.status shouldBe HttpStatus.NOT_FOUND
        }

        "GET /v1/api-keys/by-account/current returns masked keys for current account" {
            val created = createKey().body()!!

            val response = listForCurrentAccount()

            response.status() shouldBe HttpStatus.OK
            val items = response.body()!!.items
            items shouldHaveSize 1
            val item = items.first()
            item.apiKeyId shouldBe created.apiKeyId
            item.maskedKey shouldBe "key-****${created.apiKey.takeLast(4)}"
            item.accountUid shouldBe ACCOUNT_UID
            item.createdAt shouldBe created.createdAt
        }

        "GET /v1/api-keys/by-account/current returns empty list when no keys exist" {
            listForCurrentAccount().body()!!.items shouldBe emptyList()
        }

        "GET /v1/api-keys/by-creator/current returns keys created by current user" {
            createKey()

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/api-keys/by-creator/current"),
                Argument.of(ApiKeySummaryListResponse::class.java)
            )

            response.status() shouldBe HttpStatus.OK
            val items = response.body()!!.items
            items.shouldNotBeEmpty()
            items.all { it.createdByUid == USER_UID } shouldBe true
        }

        "GET /v1/api-keys/by-creator/current returns empty list when no keys exist" {
            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/api-keys/by-creator/current"),
                Argument.of(ApiKeySummaryListResponse::class.java)
            )

            response.status() shouldBe HttpStatus.OK
            response.body()!!.items shouldBe emptyList()
        }

        "GET /v1/api-keys/by-creator/{createdByUid} returns keys for given creator" {
            LocalStackDynamoDbFactory.client.putItem(
                builder()
                    .tableName(LocalStackDynamoDbFactory.API_KEYS_TABLE_NAME)
                    .item(mapOf(
                        "apiKey" to AttributeValue.builder().s("key-TESTKEY001").build(),
                        "apiKeyId" to AttributeValue.builder().s("AKTEST001").build(),
                        "accountUid" to AttributeValue.builder().s(ACCOUNT_UID.toString()).build(),
                        "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
                        "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
                    ))
                    .build()
            ).get()

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/api-keys/by-creator/$USER_UID"),
                Argument.of(ApiKeySummaryListResponse::class.java)
            )

            response.status() shouldBe HttpStatus.OK
            val items = response.body()!!.items
            items.shouldNotBeEmpty()
            items.all { it.createdByUid == USER_UID } shouldBe true
        }

        "DELETE /v1/api-keys/by-id/{apiKeyId} removes key and returns 204" {
            val created = createKey().body()!!

            val deleteResponse = client.toBlocking().exchange(
                HttpRequest.DELETE<Any>("/v1/api-keys/by-id/${created.apiKeyId}"),
                Unit::class.java
            )
            deleteResponse.status() shouldBe HttpStatus.NO_CONTENT

            listForCurrentAccount().body()!!.items.none { it.apiKeyId == created.apiKeyId } shouldBe true
        }

        "DELETE /v1/api-keys/by-id/{apiKeyId} accepts a request with a non-json content type" {
            val created = createKey().body()!!

            val deleteResponse = client.toBlocking().exchange(
                HttpRequest.DELETE<Any>("/v1/api-keys/by-id/${created.apiKeyId}")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED),
                Unit::class.java
            )

            deleteResponse.status() shouldBe HttpStatus.NO_CONTENT
            listForCurrentAccount().body()!!.items shouldBe emptyList()
        }

        "DELETE /v1/api-keys/by-id/{apiKeyId} returns 404 when key does not exist" {
            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.DELETE<Any>("/v1/api-keys/by-id/AKNONEXISTENT"),
                    String::class.java
                )
            }
            ex.status shouldBe HttpStatus.NOT_FOUND
        }

        "DELETE /v1/api-keys removes key and returns 204" {
            val apiKey = createKey().body()!!.apiKey

            val deleteResponse = client.toBlocking().exchange(
                HttpRequest.DELETE("/v1/api-keys", mapOf("apiKey" to apiKey)),
                Unit::class.java
            )
            deleteResponse.status() shouldBe HttpStatus.NO_CONTENT

            listForCurrentAccount().body()!!.items shouldBe emptyList()
        }

        "DELETE /v1/api-keys returns 404 when key does not exist" {
            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.DELETE("/v1/api-keys", mapOf("apiKey" to "key-NONEXISTENT")),
                    String::class.java
                )
            }
            ex.status shouldBe HttpStatus.NOT_FOUND
        }
    }
}
