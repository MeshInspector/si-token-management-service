package io.smileinspector.tokenservice.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import jakarta.inject.Singleton
import org.testcontainers.localstack.LocalStackContainer
import org.testcontainers.utility.DockerImageName
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition
import software.amazon.awssdk.services.dynamodb.model.BillingMode
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement
import software.amazon.awssdk.services.dynamodb.model.KeyType
import software.amazon.awssdk.services.dynamodb.model.Projection
import software.amazon.awssdk.services.dynamodb.model.ProjectionType
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType

@Factory
class LocalStackDynamoDbFactory {

    companion object {
        const val PUBLIC_TOKENS_TABLE_NAME = "public-tokens-test"
        const val API_KEYS_TABLE_NAME = "api-keys-test"

        val container: LocalStackContainer = LocalStackContainer(
            DockerImageName.parse("localstack/localstack:3")
        ).also { it.start() }

        val client: DynamoDbAsyncClient = DynamoDbAsyncClient.builder()
            .endpointOverride(container.endpoint)
            .credentialsProvider(
                StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(container.accessKey, container.secretKey)
                )
            )
            .region(Region.of(container.region))
            .build()

        fun clearPublicTokensTable() {
            runCatching {
                val items = client.scan { it.tableName(PUBLIC_TOKENS_TABLE_NAME) }.get().items()
                items.forEach { item ->
                    client.deleteItem { req ->
                        req.tableName(PUBLIC_TOKENS_TABLE_NAME).key(mapOf("token" to item["token"]))
                    }.get()
                }
            }
        }

        fun clearApiKeysTable() {
            runCatching {
                val items = client.scan { it.tableName(API_KEYS_TABLE_NAME) }.get().items()
                items.forEach { item ->
                    client.deleteItem { req ->
                        req.tableName(API_KEYS_TABLE_NAME).key(mapOf("apiKey" to item["apiKey"]))
                    }.get()
                }
            }
        }

        fun createTables() {
            runCatching {
                client.createTable { req ->
                    req.tableName(PUBLIC_TOKENS_TABLE_NAME)
                        .keySchema(
                            KeySchemaElement.builder().attributeName("token").keyType(KeyType.HASH).build()
                        )
                        .attributeDefinitions(
                            AttributeDefinition.builder().attributeName("token").attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder().attributeName("accountUid").attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder().attributeName("createdByUid").attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder().attributeName("tokenId").attributeType(ScalarAttributeType.S).build(),
                        )
                        .globalSecondaryIndexes(
                            GlobalSecondaryIndex.builder()
                                .indexName("accountUid-index")
                                .keySchema(KeySchemaElement.builder().attributeName("accountUid").keyType(KeyType.HASH).build())
                                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                                .build(),
                            GlobalSecondaryIndex.builder()
                                .indexName("createdByUid-index")
                                .keySchema(KeySchemaElement.builder().attributeName("createdByUid").keyType(KeyType.HASH).build())
                                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                                .build(),
                            GlobalSecondaryIndex.builder()
                                .indexName("tokenId-index")
                                .keySchema(KeySchemaElement.builder().attributeName("tokenId").keyType(KeyType.HASH).build())
                                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                                .build()
                        )
                        .billingMode(BillingMode.PAY_PER_REQUEST)
                }.get()

                client.createTable { req ->
                    req.tableName(API_KEYS_TABLE_NAME)
                        .keySchema(
                            KeySchemaElement.builder().attributeName("apiKey").keyType(KeyType.HASH).build()
                        )
                        .attributeDefinitions(
                            AttributeDefinition.builder().attributeName("apiKey").attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder().attributeName("accountUid").attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder().attributeName("createdByUid").attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder().attributeName("apiKeyId").attributeType(ScalarAttributeType.S).build(),
                        )
                        .globalSecondaryIndexes(
                            GlobalSecondaryIndex.builder()
                                .indexName("accountUid-index")
                                .keySchema(KeySchemaElement.builder().attributeName("accountUid").keyType(KeyType.HASH).build())
                                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                                .build(),
                            GlobalSecondaryIndex.builder()
                                .indexName("createdByUid-index")
                                .keySchema(KeySchemaElement.builder().attributeName("createdByUid").keyType(KeyType.HASH).build())
                                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                                .build(),
                            GlobalSecondaryIndex.builder()
                                .indexName("apiKeyId-index")
                                .keySchema(KeySchemaElement.builder().attributeName("apiKeyId").keyType(KeyType.HASH).build())
                                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                                .build()
                        )
                        .billingMode(BillingMode.PAY_PER_REQUEST)
                }.get()
            }
        }
    }

    @Singleton
    @Replaces(DynamoDbAsyncClient::class)
    fun dynamoDbClient(): DynamoDbAsyncClient = client
}
