package com.sbro.emucoreh.ui.hub

import com.sbro.emucoreh.data.hub.HubItem
import com.sbro.emucoreh.data.hub.HubKind
import org.junit.Assert.assertEquals
import org.junit.Test

class HubUiStateTest {
    @Test
    fun defaultOrderIsNewestFirstAndStable() {
        val older = item(id = "older", publishedAt = "2025-03-10T09:00:00Z")
        val newerB = item(id = "newer-b", title = "Beta", publishedAt = "2026-06-01T09:00:00Z")
        val newerA = item(id = "newer-a", title = "Alpha", publishedAt = "2026-06-01T09:00:00Z")

        val visible = HubUiState(items = listOf(older, newerB, newerA)).visibleItems

        assertEquals(listOf("newer-a", "newer-b", "older"), visible.map(HubItem::id))
    }

    @Test
    fun historyOrderUsesEventDateInsteadOfCatalogPublicationDate() {
        val launch = item(
            id = "launch",
            kind = HubKind.HISTORY,
            publishedAt = "2026-08-01T09:00:00Z",
            eventDate = "2000-03-04"
        )
        val slim = item(
            id = "slim",
            kind = HubKind.HISTORY,
            publishedAt = "2026-07-01T09:00:00Z",
            eventDate = "2004-11"
        )

        val visible = HubUiState(
            items = listOf(launch, slim),
            section = HubSection.HISTORY
        ).visibleItems

        assertEquals(listOf("slim", "launch"), visible.map(HubItem::id))
    }

    @Test
    fun productAndFeaturedFiltersComposeBeforeSorting() {
        val coreVFeatured = item(
            id = "corev-featured",
            products = listOf("emucorev", "playstation-vita"),
            featured = true
        )
        val coreVRegular = item(id = "corev-regular", products = listOf("emucorev"))
        val otherFeatured = item(
            id = "other-featured",
            products = listOf("dolphin", "gamecube"),
            featured = true
        )

        val visible = HubUiState(
            items = listOf(coreVRegular, otherFeatured, coreVFeatured),
            productFilter = HubProductFilter.EMUCOREV,
            featuredOnly = true
        ).visibleItems

        assertEquals(listOf("corev-featured"), visible.map(HubItem::id))
    }

    @Test
    fun ownProductAndDreamcastFiltersMatchTheirIds() {
        val own = item(id = "own", products = listOf("emucoreh"))
        val sibling = item(id = "sibling", products = listOf("emucorea"))
        val flycast = item(id = "flycast", products = listOf("flycast"))
        val ps1 = item(id = "ps1", products = listOf("ps1", "duckstation"))
        val all = listOf(own, sibling, flycast, ps1)

        assertEquals(listOf("own"), HubUiState(items = all, productFilter = HubProductFilter.EMUCOREH).visibleItems.map(HubItem::id))
        assertEquals(listOf("flycast"), HubUiState(items = all, productFilter = HubProductFilter.DREAMCAST).visibleItems.map(HubItem::id))
        assertEquals(
            setOf("sibling", "ps1"),
            HubUiState(items = all, productFilter = HubProductFilter.OTHER_EMULATORS).visibleItems.map(HubItem::id).toSet()
        )
    }

    @Test
    fun titleOrderIgnoresInputOrder() {
        val visible = HubUiState(
            items = listOf(item("z", "Zulu"), item("a", "Alpha")),
            sortOrder = HubSortOrder.TITLE_ASCENDING
        ).visibleItems

        assertEquals(listOf("a", "z"), visible.map(HubItem::id))
    }

    private fun item(
        id: String,
        title: String = id,
        kind: HubKind = HubKind.NEWS,
        publishedAt: String = "2026-01-01T00:00:00Z",
        eventDate: String? = null,
        products: List<String> = emptyList(),
        featured: Boolean = false
    ) = HubItem(
        id = id,
        kind = kind,
        title = title,
        summary = "Summary for $title",
        publishedAt = publishedAt,
        updatedAt = publishedAt,
        eventDate = eventDate,
        datePrecision = null,
        year = eventDate?.take(4)?.toIntOrNull(),
        categories = emptyList(),
        tags = emptyList(),
        relatedProductIds = products,
        featured = featured,
        priority = 0,
        canonicalUrl = "https://example.invalid/$id",
        sources = emptyList(),
        heroThumbnailUrl = null,
        heroThumbnailSha256 = null,
        heroThumbnailBytes = null,
        heroDisplayUrl = null,
        heroDisplaySha256 = null,
        heroDisplayBytes = null,
        heroOriginalUrl = null,
        heroOriginalSha256 = null,
        heroOriginalBytes = null,
        imageDownloadAllowed = false,
        heroAttribution = null,
        heroSourceUrl = null,
        heroLicenseId = null,
        heroLicenseUrl = null,
        providerId = null,
        channelTitle = null,
        sourceLanguage = null,
        isFavorite = false
    )
}
