package io.smileinspector.tokenservice.repository

import io.micronaut.context.annotation.Value
import io.smileinspector.tokenservice.repository.dto.PublicTokenItem
import jakarta.inject.Singleton
import kotlinx.coroutines.future.await
import org.slf4j.LoggerFactory
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import software.amazon.awssdk.services.dynamodb.model.DeleteItemRequest
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest
import software.amazon.awssdk.services.dynamodb.model.QueryRequest
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest
import java.util.UUID

private const val HEALTH_CHECK_KEY = "health-check"

@Singleton
open class PublicTokenStorage(
    private val dynamoDbAsyncClient: DynamoDbAsyncClient,
    @Value("\${dynamodb.public-tokens-table-name}") private val tableName: String
) {

    private val logger = LoggerFactory.getLogger(this::class.java)

    open suspend fun ping() {
        val request = GetItemRequest.builder()
            .tableName(tableName)
            .key(mapOf("token" to AttributeValue.builder().s(HEALTH_CHECK_KEY).build()))
            .build()
        dynamoDbAsyncClient.getItem(request).await()
    }

    open suspend fun save(token: PublicTokenItem) {
        val item = mutableMapOf(
            "token" to AttributeValue.builder().s(token.token).build(),
            "accountUid" to AttributeValue.builder().s(token.accountUid.toString()).build(),
            "createdByUid" to AttributeValue.builder().s(token.createdByUid.toString()).build(),
            "permissionsAllowed" to AttributeValue.builder().s(token.permissionsAllowed.joinToString(",")).build(),
            "createdAt" to AttributeValue.builder().n(token.createdAt.toString()).build()
        )
        token.caseCode?.let { item["caseCode"] = AttributeValue.builder().s(it).build() }
        token.userUid?.let { item["userUid"] = AttributeValue.builder().s(it.toString()).build() }
        token.configUid?.let { item["configUid"] = AttributeValue.builder().s(it.toString()).build() }
        token.expireAt?.let { item["expireAt"] = AttributeValue.builder().n((it / 1000).toString()).build() }
        token.tokenId?.let { item["tokenId"] = AttributeValue.builder().s(it).build() }
        token.region?.let { item["region"] = AttributeValue.builder().s(it).build() }
        item["createdByRoot"] = AttributeValue.builder().bool(token.createdByRoot).build()
        if (!token.filePaths.isNullOrEmpty()) {
            item["filePaths"] = AttributeValue.builder().s(token.filePaths.joinToString(",")).build()
        }
        val request = PutItemRequest.builder()
            .tableName(tableName)
            .item(item)
            .build()
        dynamoDbAsyncClient.putItem(request).await()
    }

    open suspend fun findByToken(token: String): PublicTokenItem? {
        val key = mapOf("token" to AttributeValue.builder().s(token).build())
        val request = GetItemRequest.builder()
            .tableName(tableName)
            .key(key)
            .build()

        val response = dynamoDbAsyncClient.getItem(request).await()
        val item = response.item()
        if (item == null || item.isEmpty()) {
            logger.debug("Public token not found in DynamoDB: token=$token")
            return null
        }
        val now = System.currentTimeMillis()
        val publicTokenItem = item.toPublicTokenItem()
        if (publicTokenItem.isExpired(now)) {
            return null
        }
        return publicTokenItem
    }

    open suspend fun findByAccountUid(accountUid: UUID): List<PublicTokenItem> {
        val request = QueryRequest.builder()
            .tableName(tableName)
            .indexName("accountUid-index")
            .keyConditionExpression("#accountUid = :accountUid")
            .expressionAttributeNames(mapOf("#accountUid" to "accountUid"))
            .expressionAttributeValues(mapOf(":accountUid" to AttributeValue.builder().s(accountUid.toString()).build()))
            .build()

        val response = dynamoDbAsyncClient.query(request).await()
        return filterNotExpired(response.items())
    }

    open suspend fun findUserTokensNotCreatedByRootByAccountUid(accountUid: UUID): List<PublicTokenItem> {
        val request = QueryRequest.builder()
            .tableName(tableName)
            .indexName("accountUid-index")
            .keyConditionExpression("#accountUid = :accountUid")
            .filterExpression("attribute_exists(userUid) AND createdByRoot = :createdByRoot")
            .expressionAttributeNames(mapOf("#accountUid" to "accountUid"))
            .expressionAttributeValues(mapOf(
                ":accountUid" to AttributeValue.builder().s(accountUid.toString()).build(),
                ":createdByRoot" to AttributeValue.builder().bool(false).build()
            ))
            .build()

        val response = dynamoDbAsyncClient.query(request).await()
        return filterNotExpired(response.items())
    }

    open suspend fun findByCreatedByUid(createdByUid: UUID): List<PublicTokenItem> {
        val request = QueryRequest.builder()
            .tableName(tableName)
            .indexName("createdByUid-index")
            .keyConditionExpression("#createdByUid = :createdByUid")
            .expressionAttributeNames(mapOf("#createdByUid" to "createdByUid"))
            .expressionAttributeValues(mapOf(":createdByUid" to AttributeValue.builder().s(createdByUid.toString()).build()))
            .build()

        val response = dynamoDbAsyncClient.query(request).await()
        return filterNotExpired(response.items())
    }

    open suspend fun findByTokenId(tokenId: String): List<PublicTokenItem> {
        val request = QueryRequest.builder()
            .tableName(tableName)
            .indexName("tokenId-index")
            .keyConditionExpression("#tokenId = :tokenId")
            .expressionAttributeNames(mapOf("#tokenId" to "tokenId"))
            .expressionAttributeValues(mapOf(":tokenId" to AttributeValue.builder().s(tokenId).build()))
            .build()

        val response = dynamoDbAsyncClient.query(request).await()
        return filterNotExpired(response.items())
    }

    open suspend fun updateRegion(token: String, region: String) {
        val request = UpdateItemRequest.builder()
            .tableName(tableName)
            .key(mapOf("token" to AttributeValue.builder().s(token).build()))
            .updateExpression("SET #region = :region")
            .conditionExpression("attribute_exists(#token)")
            .expressionAttributeNames(mapOf("#region" to "region", "#token" to "token"))
            .expressionAttributeValues(mapOf(":region" to AttributeValue.builder().s(region).build()))
            .build()
        dynamoDbAsyncClient.updateItem(request).await()
    }

    open suspend fun delete(token: String) {
        val key = mapOf("token" to AttributeValue.builder().s(token).build())
        val request = DeleteItemRequest.builder()
            .tableName(tableName)
            .key(key)
            .build()
        dynamoDbAsyncClient.deleteItem(request).await()
    }

    private fun String.splitByComma(): List<String> = takeIf { it.isNotEmpty() }?.split(",") ?: emptyList()

    private fun filterNotExpired(items: List<Map<String, AttributeValue>>): List<PublicTokenItem> {
        val nowInMs = System.currentTimeMillis()
        return items
            .map { it.toPublicTokenItem() }
            .filterNot { it.isExpired(nowInMs) }
    }

    private fun Map<String, AttributeValue>.toPublicTokenItem() = PublicTokenItem(
        token = getValue("token").s(),
        accountUid = UUID.fromString(getValue("accountUid").s()),
        createdByUid = UUID.fromString(getValue("createdByUid").s()),
        createdAt = getValue("createdAt").n().toLong(),
        caseCode = get("caseCode")?.s(),
        userUid = get("userUid")?.s()?.let { UUID.fromString(it) },
        configUid = get("configUid")?.s()?.let { UUID.fromString(it) },
        permissionsAllowed = get("permissionsAllowed")?.s()?.splitByComma() ?: emptyList(),
        filePaths = get("filePaths")?.s()?.splitByComma() ?: emptyList(),
        expireAt = get("expireAt")?.n()?.toLong()?.times(1000),
        tokenId = get("tokenId")?.s(),
        region = get("region")?.s(),
        createdByRoot = get("createdByRoot")?.bool() ?: false
    )

    private fun PublicTokenItem.isExpired(nowInMs: Long): Boolean = expireAt?.let { it <= nowInMs } ?: false
}
