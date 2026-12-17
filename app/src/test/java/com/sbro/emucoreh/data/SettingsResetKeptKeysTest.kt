package com.sbro.emucoreh.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsResetKeptKeysTest {
    @Test
    fun setupStateSurvivesTheReset() {
        assertTrue(AppPreferences.survivesSettingsReset(booleanPreferencesKey("onboarding_completed")))
        assertTrue(AppPreferences.survivesSettingsReset(stringPreferencesKey("bios_paths")))
        assertTrue(AppPreferences.survivesSettingsReset(stringPreferencesKey("game_paths")))
        assertTrue(AppPreferences.survivesSettingsReset(stringPreferencesKey("emulator_data_path")))
        assertTrue(AppPreferences.survivesSettingsReset(booleanPreferencesKey("mediatek_settings_notice_shown")))
        assertTrue(AppPreferences.survivesSettingsReset(longPreferencesKey("pro_promo_hidden_until_themes")))
    }

    @Test
    fun userSettingsAreCleared() {
        assertFalse(AppPreferences.survivesSettingsReset(intPreferencesKey("theme_mode")))
        assertFalse(AppPreferences.survivesSettingsReset(stringPreferencesKey("game_menu_motion")))
        assertFalse(AppPreferences.survivesSettingsReset(intPreferencesKey("aspect_ratio")))
    }
}
