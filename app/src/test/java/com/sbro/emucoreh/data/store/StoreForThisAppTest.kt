package com.sbro.emucoreh.data.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreForThisAppTest {
    private val ps2Package = StoreFile(path = "controls/ps.ecxcontrols", sha256 = "a", bytes = 100)
    private val neutralPackage = StoreFile(path = "controls/neutral.ecxcontrols", sha256 = "b", bytes = 80)

    private fun skin(id: String, tags: List<String>, neutral: StoreFile? = null) = StoreItem(
        id = id,
        kind = StoreKind.CONTROLS,
        version = 1,
        tags = tags,
        cover = StoreFile(path = "covers/$id.webp", sha256 = "c", bytes = 1),
        packageFile = ps2Package,
        sizeBytes = 100,
        neutralPackageFile = neutral,
        neutralSizeBytes = neutral?.bytes ?: 0
    )

    private fun resolve(vararg items: StoreItem): List<StoreItem> =
        StoreSnapshot("https://example.invalid/", 1, StoreCatalog(formatVersion = 1, releaseId = "r", items = items.toList()))
            .forThisApp().catalog.items

    @Test
    fun skinsDrawnForSegaKeepTheirOwnPackage() {
        val sega = skin("sega_pad", listOf("platform:sega"))
        val kept = resolve(sega).single()
        assertEquals(ps2Package, kept.packageFile)
        assertEquals(100L, kept.sizeBytes)
    }

    @Test
    fun segaSkinWithANeutralFileStillUsesItsOwnPackage() {
        val kept = resolve(skin("sega_pad", listOf("platform:sega"), neutralPackage)).single()
        assertEquals(ps2Package, kept.packageFile)
    }

    @Test
    fun otherSkinsNeedTheNeutralFile() {
        val items = resolve(
            skin("ps_with_neutral", emptyList(), neutralPackage),
            skin("ps_without_neutral", emptyList())
        )
        assertEquals(listOf("ps_with_neutral"), items.map { it.id })
        assertEquals(neutralPackage, items.single().packageFile)
        assertEquals(80L, items.single().sizeBytes)
    }

    @Test
    fun skinsForAnotherFamilyAreHidden() {
        assertNull(resolve(skin("ps2_only", listOf("platform:ps2"), neutralPackage)).firstOrNull())
    }
}
