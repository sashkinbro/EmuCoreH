package com.sbro.emucoreh.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Per-game interface overrides and gamepad stick tuning through the profile JSON used by backups and the cloud. */
class PerGameInterfacePersistenceTest {
    private val overrides = requireNotNull(
        PerGameInterfaceSettings(
            overlayScale = 130,
            leftStickSensitivity = 160,
            invertRightStick = true,
            fpsOverlayCorner = AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_LEFT,
            autoSaveEnabled = true,
            autoSaveIntervalMinutes = 7
        ).overridesComparedWith(PerGameInterfaceSettings())
    )

    private fun profile(key: String, providedKeys: Set<String>? = null) = PerGameSettings(
        gameKey = key,
        gameTitle = "Interface $key",
        gamepadLeftStickSensitivity = 140,
        gamepadLeftStickCurve = 120,
        interfaceSettings = overrides,
        providedKeys = providedKeys
    )

    private fun PerGameSettings.roundTrip(): PerGameSettings = JSONObject(toJson().toString()).toPerGameSettings()

    @Test fun profileJsonRoundTripsInterfaceOverridesBesideStickTuning() {
        val restored = profile("/games/full.gdi").roundTrip()
        assertEquals(overrides, restored.interfaceSettings)
        assertEquals(140, restored.gamepadLeftStickSensitivity)
        assertEquals(120, restored.gamepadLeftStickCurve)
    }

    @Test fun sparseProfilesWriteInterfaceOnlyWhenOwned() {
        val owned = profile("/games/sparse.gdi", providedKeys = setOf("renderer", "interfaceSettings")).roundTrip()
        assertEquals(overrides, owned.interfaceSettings)
        val unowned = profile("/games/unowned.gdi", providedKeys = setOf("renderer")).roundTrip()
        assertNull(unowned.interfaceSettings)
    }

    @Test fun legacyAndEmptyProfilesInheritEverything() {
        assertNull(PerGameSettings(gameKey = "/games/legacy.gdi", gameTitle = "Legacy").roundTrip().interfaceSettings)
        val empty = PerGameSettings(
            gameKey = "/games/empty.gdi",
            gameTitle = "Empty",
            interfaceSettings = PerGameInterfaceSettings()
        )
        assertNull(empty.roundTrip().interfaceSettings)
    }

    @Test fun interfaceOverridesNestInsideTheProfileObject() {
        val item = profile("/games/nested.gdi").toJson()
        val nested = item.getJSONObject("interfaceSettings")
        assertEquals(130, nested.getInt("overlayScale"))
        assertFalse("interface keys must not leak to the profile's top level", item.has("overlayScale"))
    }

    @Test fun hostileInterfaceValuesAreClampedOnRead() {
        val hostile = profile("/games/hostile.gdi").toJson()
        hostile.getJSONObject("interfaceSettings")
            .put("overlayScale", 9999)
            .put("autoSaveIntervalMinutes", -4)
        val clamped = hostile.toPerGameSettings().interfaceSettings!!
        assertEquals(PerGameInterfaceSettings.OVERLAY_SCALE_MAX, clamped.overlayScale)
        assertEquals(PerGameInterfaceSettings.AUTO_SAVE_INTERVAL_MIN, clamped.autoSaveIntervalMinutes)
    }

    @Test fun stickTuningRoundTripsAndClamps() {
        val restored = PerGameSettings(
            gameKey = "/games/stick-tuning.gdi",
            gameTitle = "Stick Tuning",
            gamepadLeftStickNegativeDeadzone = 7,
            gamepadRightStickNegativeDeadzone = 8,
            gamepadLeftStickAntiDeadzone = 9,
            gamepadRightStickAntiDeadzone = 10,
            gamepadLeftStickCurve = 120,
            gamepadRightStickCurve = 110
        ).roundTrip()
        assertEquals(7, restored.gamepadLeftStickNegativeDeadzone)
        assertEquals(8, restored.gamepadRightStickNegativeDeadzone)
        assertEquals(9, restored.gamepadLeftStickAntiDeadzone)
        assertEquals(10, restored.gamepadRightStickAntiDeadzone)
        assertEquals(120, restored.gamepadLeftStickCurve)
        assertEquals(110, restored.gamepadRightStickCurve)

        val hostile = PerGameSettings(gameKey = "/games/h.gdi", gameTitle = "H").toJson()
            .put("gamepadLeftStickNegativeDeadzone", 999)
            .put("gamepadRightStickAntiDeadzone", -5)
            .put("gamepadLeftStickCurve", 10)
            .put("gamepadRightStickCurve", 9999)
            .toPerGameSettings()
        assertEquals(AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX, hostile.gamepadLeftStickNegativeDeadzone)
        assertEquals(0, hostile.gamepadRightStickAntiDeadzone)
        assertEquals(AppPreferences.GAMEPAD_STICK_CURVE_MIN, hostile.gamepadLeftStickCurve)
        assertEquals(AppPreferences.GAMEPAD_STICK_CURVE_MAX, hostile.gamepadRightStickCurve)
    }

    @Test fun stickTuningAndExternalPadPreferenceTravelWithTheCloudProfile() {
        listOf(
            "gamepadLeftStickNegativeDeadzone", "gamepadRightStickNegativeDeadzone",
            "gamepadLeftStickAntiDeadzone", "gamepadRightStickAntiDeadzone",
            "gamepadLeftStickCurve", "gamepadRightStickCurve", "preferExternalGamepadPlayerOne"
        ).forEach { assertTrue("cloud profile lacks $it", it in AppPreferences.EMULATOR_CLOUD_KEYS) }
    }

    @Test fun cloudProfileRoundTripKeepsInterfaceOverrides() {
        // Firestore hands numbers back as Long and arrays as lists; mimic that round trip.
        val exported = profile("/games/cloud.gdi").toJson()
        val cloud = exported.toFirestoreLike().toJsonObject()
        assertTrue(cloud.has("interfaceSettings"))
        assertEquals(overrides, cloud.toPerGameSettings().interfaceSettings)
    }

    private fun JSONObject.toFirestoreLike(): Map<String, Any?> = buildMap {
        keys().forEach { key -> put(key, opt(key).toFirestoreLikeValue()) }
    }

    private fun Any?.toFirestoreLikeValue(): Any? = when (this) {
        null, JSONObject.NULL -> null
        is JSONObject -> toFirestoreLike()
        is JSONArray -> (0 until length()).map { opt(it).toFirestoreLikeValue() }
        is Int -> toLong()
        is Number -> toDouble()
        else -> this
    }

    private fun Map<*, *>.toJsonObject(): JSONObject = JSONObject().apply {
        forEach { (key, value) -> if (key is String) put(key, value.toJsonValue()) }
    }

    private fun Any?.toJsonValue(): Any = when (this) {
        null -> JSONObject.NULL
        is Map<*, *> -> toJsonObject()
        is List<*> -> JSONArray().apply { this@toJsonValue.forEach { put(it.toJsonValue()) } }
        else -> this
    }
}
