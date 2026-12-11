package io.smileinspector.tokenservice.repository

import io.micronaut.context.annotation.Value
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import jakarta.inject.Singleton
import kotlinx.coroutines.future.await
import org.slf4j.LoggerFactory
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import software.amazon.awssdk.services.dynamodb.model.DeleteItemRequest
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest
import software.amazon.awssdk.services.dynamodb.model.QueryRequest
import java.util.UUID

@Singleton
open class ApiKeyStorage(
    private val dynamoDbAsyncClient: DynamoDbAsyncClient,
    @Value("\${dynamodb.api-keys-table-name}") private val tableName: String
) {

    private val logger = LoggerFactory.getLogger(this::class.java)

    open suspend fun save(apiKey: ApiKeyItem) {
        val item = mutableMapOf(
            "apiKey" to AttributeValue.builder().s(apiKey.apiKey).build(),
            "apiKeyId" to AttributeValue.builder().s(apiKey.apiKeyId).build(),
            "accountUid" to AttributeValue.builder().s(apiKey.accountUid.toString()).build(),
            "createdByUid" to AttributeValue.builder().s(apiKey.createdByUid.toString()).build(),
            "createdAt" to AttributeValue.builder().n(apiKey.createdAt.toString()).build()
        )
        if (apiKey.expireAt != null) {
            item["expireAt"] = AttributeValue.builder().n((apiKey.expireAt / 1000).toString()).build()
        }
        apiKey.name?.let { item["name"] = AttributeValue.builder().s(it).build() }

        val request = PutItemRequest.builder()
            .tableName(tableName)
            .item(item)
            .build()
        dynamoDbAsyncClient.putItem(request).await()
    }

    open suspend fun findByApiKey(apiKey: String): ApiKeyItem? {
        val key = mapOf("apiKey" to AttributeValue.builder().s(apiKey).build())
        val request = GetItemRequest.builder()
            .tableName(tableName)
            .key(key)
            .build()

        val response = dynamoDbAsyncClient.getItem(request).await()
        val item = response.item()
        if (item == null || item.isEmpty()) {
            logger.debug("API key not found in DynamoDB: apiKey=$apiKey")
            return null
        }
        val now = System.currentTimeMillis()
        val apiKeyItem = item.toApiKeyItem()
        if (apiKeyItem.isExpired(now)) {
            return null
        }
        return apiKeyItem
    }

    open suspend fun findByAccountUid(accountUid: UUID): List<ApiKeyItem> {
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

    open suspend fun findByCreatedByUid(createdByUid: UUID): List<ApiKeyItem> {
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

    open suspend fun findByApiKeyId(apiKeyId: String): ApiKeyItem? {
        val request = QueryRequest.builder()
            .tableName(tableName)
            .indexName("apiKeyId-index")
            .keyConditionExpression("#apiKeyId = :apiKeyId")
            .expressionAttributeNames(mapOf("#apiKeyId" to "apiKeyId"))
            .expressionAttributeValues(mapOf(":apiKeyId" to AttributeValue.builder().s(apiKeyId).build()))
            .build()

        val response = dynamoDbAsyncClient.query(request).await()
        return response.items()
            .map { it.toApiKeyItem() }
            .firstOrNull { !it.isExpired(System.currentTimeMillis()) }
    }

    open suspend fun delete(apiKey: String) {
        val key = mapOf("apiKey" to AttributeValue.builder().s(apiKey).build())
        val request = DeleteItemRequest.builder()
            .tableName(tableName)
            .key(key)
            .build()
        dynamoDbAsyncClient.deleteItem(request).await()
    }

    private fun filterNotExpired(items: List<Map<String, AttributeValue>>): List<ApiKeyItem> {
        val nowInMs = System.currentTimeMillis()
        return items
            .map { it.toApiKeyItem() }
            .filterNot { it.isExpired(nowInMs) }
    }

    private fun Map<String, AttributeValue>.toApiKeyItem() = ApiKeyItem(
        apiKey = getValue("apiKey").s(),
        apiKeyId = getValue("apiKeyId").s(),
        accountUid = UUID.fromString(getValue("accountUid").s()),
        createdByUid = UUID.fromString(getValue("createdByUid").s()),
        createdAt = getValue("createdAt").n().toLong(),
        expireAt = get("expireAt")?.n()?.toLong()?.times(1000),
        name = get("name")?.s()
    )

    private fun ApiKeyItem.isExpired(nowInMs: Long): Boolean = expireAt?.let { it <= nowInMs } ?: false
}
