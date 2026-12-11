package io.smileinspector.tokenservice.controller.external

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.StringSpec
import io.kotest.core.test.TestCase
import io.kotest.matchers.collections.shouldNotBeEmpty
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
import io.mockk.coVerify
import io.mockk.slot
import io.smileinspector.tokenservice.dto.CaseTokenClaimsResponse
import io.smileinspector.tokenservice.dto.CaseTokenResponse
import io.smileinspector.tokenservice.dto.DeleteTokenRequest
import io.smileinspector.tokenservice.dto.IssueUserTokenResponse
import io.smileinspector.tokenservice.dto.PublicTokenItemListResponse
import io.smileinspector.tokenservice.client.dto.CasePatientShareRequest
import io.smileinspector.tokenservice.mock.LocalStackDynamoDbFactory
import io.smileinspector.tokenservice.mock.MockCasesApiClientFactory
import java.util.UUID
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest

@MicronautTest(transactional = false, environments = [Environment.TEST])
class PublicTokenControllerTest(
    @param:Client("/") val client: HttpClient
) : StringSpec() {

    companion object {
        val USER_UID = UUID.fromString("00000000-0000-0000-0000-000000000001")
        val ACCOUNT_UID = UUID.fromString("00000000-0000-0000-0000-000000000002")
        const val CLAIMS_TOKEN = "pt-CLAIMSTEST"
    }

    override suspend fun beforeSpec(spec: Spec) {
        LocalStackDynamoDbFactory.createTables()
    }

    override suspend fun beforeTest(testCase: TestCase) {
        LocalStackDynamoDbFactory.clearPublicTokensTable()
        LocalStackDynamoDbFactory.clearApiKeysTable()
    }

    init {
        "POST /v1/tokens/cases/{code} creates token and returns 201" {
            val response = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-001", emptyMap<String, Any>()),
                CaseTokenResponse::class.java
            )

            response.status() shouldBe HttpStatus.CREATED
            response.body()!!.token shouldStartWith "pt-"
            response.body()!!.tokenId shouldStartWith "GR"
        }

        "POST /v1/tokens/cases/{code} saves token with correct account and creator" {
            val createResponse = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-002", emptyMap<String, Any>()),
                CaseTokenResponse::class.java
            )
            val token = createResponse.body()!!.token

            val listResponse = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/by-account/current"),
                Argument.of(PublicTokenItemListResponse::class.java)
            )

            val items = listResponse.body()!!.items
            items.any { it.token == token } shouldBe true
            items.first { it.token == token }.accountUid shouldBe ACCOUNT_UID
            items.first { it.token == token }.createdByUid shouldBe USER_UID
            items.first { it.token == token }.caseCode shouldBe "CASE-002"
            items.first { it.token == token }.filePaths shouldBe emptyList()
            items.first { it.token == token }.tokenId shouldBe createResponse.body()!!.tokenId
        }

        "POST /v1/tokens/cases/{code} saves filePaths when provided in request body" {
            val createResponse = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-FP-001", mapOf("filePaths" to listOf("file1.stl", "file2.stl"))),
                CaseTokenResponse::class.java
            )
            val token = createResponse.body()!!.token

            val listResponse = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/by-account/current"),
                Argument.of(PublicTokenItemListResponse::class.java)
            )

            listResponse.body()!!.items.first { it.token == token }.filePaths shouldBe listOf("file1.stl", "file2.stl")
        }

        "GET /v1/tokens/cases/{code} returns filePaths from token claims" {
            LocalStackDynamoDbFactory.client.putItem(
                PutItemRequest.builder()
                    .tableName(LocalStackDynamoDbFactory.PUBLIC_TOKENS_TABLE_NAME)
                    .item(mapOf(
                        "token" to AttributeValue.builder().s(CLAIMS_TOKEN).build(),
                        "accountUid" to AttributeValue.builder().s(ACCOUNT_UID.toString()).build(),
                        "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
                        "permissionsAllowed" to AttributeValue.builder().s("cms_cases_read,patient_case_read").build(),
                        "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
                        "caseCode" to AttributeValue.builder().s("CASE-CLAIMS-001").build(),
                        "filePaths" to AttributeValue.builder().s("path/to/file1.stl,path/to/file2.stl").build(),
                        "tokenId" to AttributeValue.builder().s("GR2232332").build(),
                    ))
                    .build()
            ).get()

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/cases/CASE-CLAIMS-001"),
                CaseTokenClaimsResponse::class.java
            )

            response.status() shouldBe HttpStatus.OK
            response.body()!!.caseCode shouldBe "CASE-CLAIMS-001"
            response.body()!!.filePaths shouldBe listOf("path/to/file1.stl", "path/to/file2.stl")
            response.body()!!.tokenId shouldBe "GR2232332"
        }

        "GET /v1/tokens/cases/{code} returns empty filePaths when not set on token" {
            LocalStackDynamoDbFactory.client.putItem(
                PutItemRequest.builder()
                    .tableName(LocalStackDynamoDbFactory.PUBLIC_TOKENS_TABLE_NAME)
                    .item(mapOf(
                        "token" to AttributeValue.builder().s(CLAIMS_TOKEN).build(),
                        "accountUid" to AttributeValue.builder().s(ACCOUNT_UID.toString()).build(),
                        "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
                        "permissionsAllowed" to AttributeValue.builder().s("cms_cases_read,patient_case_read").build(),
                        "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
                        "caseCode" to AttributeValue.builder().s("CASE-CLAIMS-002").build(),
                        "tokenId" to AttributeValue.builder().s("GR-CLAIMS-002").build(),
                    ))
                    .build()
            ).get()

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/cases/CASE-CLAIMS-002"),
                CaseTokenClaimsResponse::class.java
            )

            response.status() shouldBe HttpStatus.OK
            response.body()!!.filePaths shouldBe emptyList()
            response.body()!!.tokenId shouldBe "GR-CLAIMS-002"
            response.body()!!.region shouldBe null
        }

        "POST /v1/tokens/cases/{code} saves region and returns it in token claims" {
            val createResponse = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-REGION-001", mapOf("filePaths" to listOf("file1.stl"), "region" to "eu-central-1")),
                CaseTokenResponse::class.java
            )

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/${createResponse.body()!!.tokenId}"),
                CaseTokenClaimsResponse::class.java
            )

            response.body()!!.region shouldBe "eu-central-1"
        }

        "GET /v1/tokens/cases/{code} returns region from token claims" {
            LocalStackDynamoDbFactory.client.putItem(
                PutItemRequest.builder()
                    .tableName(LocalStackDynamoDbFactory.PUBLIC_TOKENS_TABLE_NAME)
                    .item(mapOf(
                        "token" to AttributeValue.builder().s(CLAIMS_TOKEN).build(),
                        "accountUid" to AttributeValue.builder().s(ACCOUNT_UID.toString()).build(),
                        "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
                        "permissionsAllowed" to AttributeValue.builder().s("cms_cases_read,patient_case_read").build(),
                        "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
                        "caseCode" to AttributeValue.builder().s("CASE-CLAIMS-003").build(),
                        "tokenId" to AttributeValue.builder().s("GR-CLAIMS-003").build(),
                        "region" to AttributeValue.builder().s("us-east-1").build(),
                    ))
                    .build()
            ).get()

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/cases/CASE-CLAIMS-003"),
                CaseTokenClaimsResponse::class.java
            )

            response.body()!!.region shouldBe "us-east-1"
        }

        "GET /v1/tokens/{tokenId} returns token claims for given tokenId" {
            LocalStackDynamoDbFactory.client.putItem(
                PutItemRequest.builder()
                    .tableName(LocalStackDynamoDbFactory.PUBLIC_TOKENS_TABLE_NAME)
                    .item(mapOf(
                        "token" to AttributeValue.builder().s("pt-BYGRANT").build(),
                        "accountUid" to AttributeValue.builder().s(ACCOUNT_UID.toString()).build(),
                        "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
                        "permissionsAllowed" to AttributeValue.builder().s("cms_cases_read,patient_case_read").build(),
                        "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
                        "caseCode" to AttributeValue.builder().s("CASE-GRANT-001").build(),
                        "filePaths" to AttributeValue.builder().s("path/to/file1.stl,path/to/file2.stl").build(),
                        "tokenId" to AttributeValue.builder().s("GR-GRANT-001").build(),
                    ))
                    .build()
            ).get()

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/GR-GRANT-001"),
                CaseTokenClaimsResponse::class.java
            )

            response.status() shouldBe HttpStatus.OK
            response.body()!!.caseCode shouldBe "CASE-GRANT-001"
            response.body()!!.tokenId shouldBe "GR-GRANT-001"
            response.body()!!.filePaths shouldBe listOf("path/to/file1.stl", "path/to/file2.stl")
            response.body()!!.accountUid shouldBe ACCOUNT_UID
        }

        "POST /v1/tokens/cases/{code} records the share in the case history" {
            val shared = slot<CasePatientShareRequest>()

            val response = client.toBlocking().exchange(
                HttpRequest.POST(
                    "/v1/tokens/cases/CASE-SHARE-001",
                    mapOf(
                        "filePaths" to listOf("upper.stl", "lower.stl"),
                        "revisionUid" to "REV-1",
                        "revisionName" to "Revision 1"
                    )
                ),
                CaseTokenResponse::class.java
            )

            coVerify { MockCasesApiClientFactory.mock.sharePatientLink("CASE-SHARE-001", capture(shared)) }
            shared.captured.ref shouldBe response.body()!!.token
            shared.captured.filePaths shouldBe listOf("upper.stl", "lower.stl")
            shared.captured.revisionUid shouldBe "REV-1"
            shared.captured.revisionName shouldBe "Revision 1"
        }

        "POST /v1/tokens/cases/{code} shares without revision data when it is not provided" {
            val shared = slot<CasePatientShareRequest>()

            client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-SHARE-002", mapOf("filePaths" to listOf("upper.stl"))),
                CaseTokenResponse::class.java
            )

            coVerify { MockCasesApiClientFactory.mock.sharePatientLink("CASE-SHARE-002", capture(shared)) }
            shared.captured.revisionUid shouldBe null
            shared.captured.revisionName shouldBe null
        }

        "GET /v1/tokens/{tokenId} returns 404 when tokenId does not exist" {
            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.GET<Any>("/v1/tokens/GR-NONEXISTENT"),
                    String::class.java
                )
            }
            ex.status shouldBe HttpStatus.NOT_FOUND
        }

        "GET /v1/tokens/by-account/current returns tokens for current account" {
            client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-003", emptyMap<String, Any>()),
                CaseTokenResponse::class.java
            )

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/by-account/current"),
                Argument.of(PublicTokenItemListResponse::class.java)
            )

            response.status() shouldBe HttpStatus.OK
            val items = response.body()!!.items
            items.shouldNotBeEmpty()
            items.all { it.accountUid == ACCOUNT_UID } shouldBe true
        }

        "GET /v1/tokens/by-creator/current returns tokens created by current user" {
            client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-004", emptyMap<String, Any>()),
                CaseTokenResponse::class.java
            )

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/by-creator/current"),
                Argument.of(PublicTokenItemListResponse::class.java)
            )

            response.status() shouldBe HttpStatus.OK
            val items = response.body()!!.items
            items.all { it.createdByUid == USER_UID } shouldBe true
        }

        "GET /v1/tokens/by-account/current returns empty list when no tokens exist" {
            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/by-account/current"),
                Argument.of(PublicTokenItemListResponse::class.java)
            )

            response.status() shouldBe HttpStatus.OK
            response.body()!!.items shouldBe emptyList()
        }

        "GET /v1/tokens/by-creator/current returns empty list when no tokens exist" {
            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/by-creator/current"),
                Argument.of(PublicTokenItemListResponse::class.java)
            )

            response.status() shouldBe HttpStatus.OK
            response.body()!!.items shouldBe emptyList()
        }

        "DELETE /v1/tokens removes token and returns 204" {
            val createResponse = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/cases/CASE-DEL-001", emptyMap<String, Any>()),
                CaseTokenResponse::class.java
            )
            val token = createResponse.body()!!.token

            val deleteResponse = client.toBlocking().exchange(
                HttpRequest.DELETE("/v1/tokens", DeleteTokenRequest(token)),
                Unit::class.java
            )
            deleteResponse.status() shouldBe HttpStatus.NO_CONTENT

            val listResponse = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/tokens/by-account/current"),
                Argument.of(PublicTokenItemListResponse::class.java)
            )
            listResponse.body()!!.items.none { it.token == token } shouldBe true
        }

        "POST /v1/tokens/users/{userUid} creates user token and returns 201" {
            LocalStackDynamoDbFactory.client.putItem(
                PutItemRequest.builder()
                    .tableName(LocalStackDynamoDbFactory.API_KEYS_TABLE_NAME)
                    .item(mapOf(
                        "apiKey" to AttributeValue.builder().s("key-TESTUSER001").build(),
                        "apiKeyId" to AttributeValue.builder().s("AKUSER001").build(),
                        "accountUid" to AttributeValue.builder().s(ACCOUNT_UID.toString()).build(),
                        "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
                        "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
                    ))
                    .build()
            ).get()

            val response = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/users/$USER_UID", mapOf("apiKey" to "key-TESTUSER001")),
                IssueUserTokenResponse::class.java
            )

            response.status() shouldBe HttpStatus.CREATED
            response.body()!!.token shouldStartWith "pt-"
            response.body()!!.expireAt shouldNotBe null
        }

        "POST /v1/tokens/users/{userUid} returns same token on second call if first has not expired" {
            LocalStackDynamoDbFactory.client.putItem(
                PutItemRequest.builder()
                    .tableName(LocalStackDynamoDbFactory.API_KEYS_TABLE_NAME)
                    .item(mapOf(
                        "apiKey" to AttributeValue.builder().s("key-TESTUSER002").build(),
                        "apiKeyId" to AttributeValue.builder().s("AKUSER002").build(),
                        "accountUid" to AttributeValue.builder().s(ACCOUNT_UID.toString()).build(),
                        "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
                        "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
                    ))
                    .build()
            ).get()

            val firstResponse = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/users/$USER_UID", mapOf("apiKey" to "key-TESTUSER002")),
                IssueUserTokenResponse::class.java
            )
            val secondResponse = client.toBlocking().exchange(
                HttpRequest.POST("/v1/tokens/users/$USER_UID", mapOf("apiKey" to "key-TESTUSER002")),
                IssueUserTokenResponse::class.java
            )

            secondResponse.body()!!.token shouldBe firstResponse.body()!!.token
        }

        "POST /v1/tokens/users/{userUid} returns 404 when api key does not exist" {
            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.POST("/v1/tokens/users/$USER_UID", mapOf("apiKey" to "key-NONEXISTENT")),
                    String::class.java
                )
            }
            ex.status shouldBe HttpStatus.NOT_FOUND
        }

        "DELETE /v1/tokens returns 404 when token does not exist" {
            val ex = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.DELETE("/v1/tokens", DeleteTokenRequest("pt-NONEXISTENT")),
                    String::class.java
                )
            }
            ex.status shouldBe HttpStatus.NOT_FOUND
        }
    }
}