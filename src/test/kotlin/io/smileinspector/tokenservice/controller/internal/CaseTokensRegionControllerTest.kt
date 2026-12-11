package io.smileinspector.tokenservice.controller.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.StringSpec
import io.kotest.core.test.TestCase
import io.kotest.matchers.shouldBe
import io.micronaut.context.env.Environment
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.tokenservice.dto.MoveCaseTokensToRegionRequest
import io.smileinspector.tokenservice.mock.LocalStackDynamoDbFactory
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest
import java.util.UUID

@MicronautTest(transactional = false, environments = [Environment.TEST])
class CaseTokensRegionControllerTest(
    @param:Client("/") val client: HttpClient
) : StringSpec() {

    companion object {
        val USER_UID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")
        val ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000002")
    }

    override suspend fun beforeSpec(spec: Spec) {
        LocalStackDynamoDbFactory.createTables()
    }

    override suspend fun beforeTest(testCase: TestCase) {
        LocalStackDynamoDbFactory.clearPublicTokensTable()
    }

    init {
        "PUT /v1/tokens/cases/{code}/region moves only the given tokens of the case" {
            putToken("pt-A", "CASE-R-1", "GR-A", "us-east-1")
            putToken("pt-B", "CASE-R-1", "GR-B", "us-east-1")
            putToken("pt-C", "CASE-R-1", "GR-C", "us-east-1")

            val response = move("CASE-R-1", "selectel", "GR-A", "GR-B", "GR-UNKNOWN")

            response.status() shouldBe HttpStatus.NO_CONTENT
            regionOf("pt-A") shouldBe "selectel"
            regionOf("pt-B") shouldBe "selectel"
            regionOf("pt-C") shouldBe "us-east-1"
        }

        "PUT /v1/tokens/cases/{code}/region sets the region of a token that had none" {
            putToken("pt-D", "CASE-R-2", "GR-D", region = null)

            move("CASE-R-2", "eu-central-1", "GR-D")

            regionOf("pt-D") shouldBe "eu-central-1"
        }

        "PUT /v1/tokens/cases/{code}/region rejects a token of another case and moves nothing" {
            putToken("pt-E", "CASE-R-3", "GR-E", "us-east-1")
            putToken("pt-F", "CASE-OTHER", "GR-F", "us-east-1")

            shouldThrow<HttpClientResponseException> { move("CASE-R-3", "selectel", "GR-E", "GR-F") }
                .status shouldBe HttpStatus.BAD_REQUEST

            regionOf("pt-E") shouldBe "us-east-1"
            regionOf("pt-F") shouldBe "us-east-1"
        }

        "PUT /v1/tokens/cases/{code}/region rejects a token of another account" {
            putToken("pt-G", "CASE-R-4", "GR-G", "us-east-1", accountUid = UUID.randomUUID())

            shouldThrow<HttpClientResponseException> { move("CASE-R-4", "selectel", "GR-G") }
                .status shouldBe HttpStatus.FORBIDDEN

            regionOf("pt-G") shouldBe "us-east-1"
        }

        "PUT /v1/tokens/cases/{code}/region rejects an empty token list" {
            shouldThrow<HttpClientResponseException> { move("CASE-R-5", "selectel") }
                .status shouldBe HttpStatus.BAD_REQUEST
        }
    }

    private fun move(code: String, region: String, vararg tokenIds: String) =
        client.toBlocking().exchange<MoveCaseTokensToRegionRequest, Any>(
            HttpRequest.PUT("/v1/tokens/cases/$code/region", MoveCaseTokensToRegionRequest(region, tokenIds.toList()))
        )

    private fun putToken(
        token: String,
        caseCode: String,
        tokenId: String,
        region: String?,
        accountUid: UUID = ACCOUNT_UID,
    ) {
        val item = mutableMapOf(
            "token" to AttributeValue.builder().s(token).build(),
            "accountUid" to AttributeValue.builder().s(accountUid.toString()).build(),
            "createdByUid" to AttributeValue.builder().s(USER_UID.toString()).build(),
            "permissionsAllowed" to AttributeValue.builder().s("patient_case_read").build(),
            "createdAt" to AttributeValue.builder().n(System.currentTimeMillis().toString()).build(),
            "caseCode" to AttributeValue.builder().s(caseCode).build(),
            "tokenId" to AttributeValue.builder().s(tokenId).build(),
        )
        region?.let { item["region"] = AttributeValue.builder().s(it).build() }
        LocalStackDynamoDbFactory.client.putItem(
            PutItemRequest.builder().tableName(LocalStackDynamoDbFactory.PUBLIC_TOKENS_TABLE_NAME).item(item).build()
        ).get()
    }

    private fun regionOf(token: String): String? =
        LocalStackDynamoDbFactory.client.getItem(
            GetItemRequest.builder()
                .tableName(LocalStackDynamoDbFactory.PUBLIC_TOKENS_TABLE_NAME)
                .key(mapOf("token" to AttributeValue.builder().s(token).build()))
                .build()
        ).get().item()["region"]?.s()
}
