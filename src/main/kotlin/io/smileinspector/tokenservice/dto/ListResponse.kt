package io.smileinspector.tokenservice.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.tokenservice.repository.dto.ApiKeyItem
import io.smileinspector.tokenservice.repository.dto.PublicTokenItem

@Serdeable
@Introspected
open class ListResponse<T>(
    open val items: List<T> = emptyList()
)

/* Needed for tests mostly to properly parse the response */
@Serdeable
@Introspected
open class PublicTokenItemListResponse(
    items: List<PublicTokenItem> = emptyList(),
) : ListResponse<PublicTokenItem>(items)

/* Needed for tests mostly to properly parse the response */
@Serdeable
@Introspected
open class ApiKeyItemListResponse(
    items: List<ApiKeyItem> = emptyList(),
) : ListResponse<ApiKeyItem>(items)

/* Needed for tests mostly to properly parse the response */
@Serdeable
@Introspected
open class ApiKeySummaryListResponse(
    items: List<ApiKeySummaryResponse> = emptyList(),
) : ListResponse<ApiKeySummaryResponse>(items)