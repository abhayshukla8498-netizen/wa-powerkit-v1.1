package com.example.data

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.R
import org.json.JSONArray
import org.json.JSONObject

enum class AvatarOption(
    val id: String,
    @DrawableRes val drawableRes: Int,
    @StringRes val labelRes: Int
) {
    EMERALD("emerald", R.drawable.ic_avatar_emerald, R.string.avatar_emerald_name),
    TEAL("teal", R.drawable.ic_avatar_teal, R.string.avatar_teal_name),
    PURPLE("purple", R.drawable.ic_avatar_purple, R.string.avatar_purple_name),
    AURORA("aurora", R.drawable.ic_avatar_aurora, R.string.avatar_aurora_name),
    CUSTOM("custom", R.drawable.ic_avatar_emerald, R.string.avatar_custom_name);

    companion object {
        fun fromId(id: String?): AvatarOption {
            return entries.firstOrNull { it.id == id } ?: EMERALD
        }
    }
}

enum class PreferredWhatsApp(val id: String) {
    AUTO("auto"),
    WHATSAPP("whatsapp"),
    WHATSAPP_BUSINESS("whatsapp_business");

    companion object {
        fun fromId(id: String?): PreferredWhatsApp {
            return entries.firstOrNull { it.id == id } ?: AUTO
        }
    }
}

data class DirectChatHistoryEntry(
    val countryCode: String,
    val phoneNumber: String,
    val messagePreview: String,
    val timestampMs: Long
)

data class UserProfile(
    val displayName: String,
    val avatar: AvatarOption,
    val isOnboardingCompleted: Boolean,
    val customAvatarPath: String? = null
)

class ProfilePreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isOnboardingCompleted(): Boolean {
        return prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
    }

    fun getDisplayName(): String {
        return prefs.getString(KEY_DISPLAY_NAME, "").orEmpty()
    }

    fun getSelectedAvatar(): AvatarOption {
        return AvatarOption.fromId(prefs.getString(KEY_AVATAR_ID, AvatarOption.EMERALD.id))
    }

    fun getCustomAvatarPath(): String? {
        return prefs.getString(KEY_CUSTOM_AVATAR_PATH, null)
    }

    fun saveCustomAvatarPath(path: String?) {
        prefs.edit().apply {
            if (path.isNullOrBlank()) remove(KEY_CUSTOM_AVATAR_PATH)
            else putString(KEY_CUSTOM_AVATAR_PATH, path)
        }.apply()
    }

    fun getUserProfile(): UserProfile {
        return UserProfile(
            displayName = getDisplayName(),
            avatar = getSelectedAvatar(),
            isOnboardingCompleted = isOnboardingCompleted(),
            customAvatarPath = getCustomAvatarPath()
        )
    }

    fun saveProfile(displayName: String, avatar: AvatarOption) {
        prefs.edit()
            .putString(KEY_DISPLAY_NAME, displayName.trim())
            .putString(KEY_AVATAR_ID, avatar.id)
            .putBoolean(KEY_ONBOARDING_COMPLETED, true)
            .apply()
    }

    fun isDarkMode(): Boolean {
        return prefs.getBoolean(KEY_IS_DARK_MODE, true)
    }

    fun setDarkMode(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_IS_DARK_MODE, enabled)
            .apply()
    }

    fun getStatusFolderUri(): String? {
        return prefs.getString(KEY_STATUS_FOLDER_URI, null)
    }

    fun saveStatusFolderUri(uriString: String) {
        prefs.edit()
            .putString(KEY_STATUS_FOLDER_URI, uriString)
            .apply()
    }

    fun clearStatusFolderUri() {
        prefs.edit()
            .remove(KEY_STATUS_FOLDER_URI)
            .apply()
    }

    fun getPreferredWhatsApp(): PreferredWhatsApp {
        return PreferredWhatsApp.fromId(
            prefs.getString(KEY_PREFERRED_WHATSAPP, PreferredWhatsApp.AUTO.id)
        )
    }

    fun setPreferredWhatsApp(preferred: PreferredWhatsApp) {
        prefs.edit()
            .putString(KEY_PREFERRED_WHATSAPP, preferred.id)
            .apply()
    }

    fun isAppLockEnabled(): Boolean {
        return prefs.getBoolean(KEY_APP_LOCK_ENABLED, false) && getAppLockPin().length == 4
    }

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_APP_LOCK_ENABLED, enabled)
            .apply()
    }

    fun getAppLockPin(): String {
        return prefs.getString(KEY_APP_LOCK_PIN, "").orEmpty()
    }

    fun saveAppLockPin(pin: String) {
        prefs.edit()
            .putString(KEY_APP_LOCK_PIN, pin)
            .putBoolean(KEY_APP_LOCK_ENABLED, pin.length == 4)
            .apply()
    }

    fun isBiometricEnabled(): Boolean {
        return prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_BIOMETRIC_ENABLED, enabled)
            .apply()
    }

    fun getDirectChatHistory(): List<DirectChatHistoryEntry> {
        val raw = prefs.getString(KEY_DIRECT_CHAT_HISTORY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<DirectChatHistoryEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val code = obj.optString("code")
                val phone = obj.optString("phone")
                if (code.isNotBlank() && phone.isNotBlank()) {
                    list.add(
                        DirectChatHistoryEntry(
                            countryCode = code,
                            phoneNumber = phone,
                            messagePreview = obj.optString("msg"),
                            timestampMs = obj.optLong("ts")
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addDirectChatHistory(entry: DirectChatHistoryEntry) {
        val current = getDirectChatHistory().filterNot {
            it.countryCode == entry.countryCode && it.phoneNumber == entry.phoneNumber
        }.toMutableList()
        current.add(0, entry)
        val trimmed = current.take(MAX_CHAT_HISTORY)
        saveDirectChatHistoryList(trimmed)
    }

    fun removeDirectChatHistory(countryCode: String, phoneNumber: String) {
        val filtered = getDirectChatHistory().filterNot {
            it.countryCode == countryCode && it.phoneNumber == phoneNumber
        }
        saveDirectChatHistoryList(filtered)
    }

    fun clearDirectChatHistory() {
        prefs.edit().remove(KEY_DIRECT_CHAT_HISTORY).apply()
    }

    private fun saveDirectChatHistoryList(list: List<DirectChatHistoryEntry>) {
        val array = JSONArray()
        list.forEach { item ->
            val obj = JSONObject().apply {
                put("code", item.countryCode)
                put("phone", item.phoneNumber)
                put("msg", item.messagePreview)
                put("ts", item.timestampMs)
            }
            array.put(obj)
        }
        prefs.edit()
            .putString(KEY_DIRECT_CHAT_HISTORY, array.toString())
            .apply()
    }

    fun recordSuccessfulAction() {
        val next = prefs.getInt(KEY_SUCCESS_ACTION_COUNT, 0) + 1
        prefs.edit().putInt(KEY_SUCCESS_ACTION_COUNT, next).apply()
    }

    fun getSuccessfulActionCount(): Int {
        return prefs.getInt(KEY_SUCCESS_ACTION_COUNT, 0)
    }

    fun hasRatedApp(): Boolean {
        return prefs.getBoolean(KEY_HAS_RATED_APP, false)
    }

    fun markAppRated() {
        prefs.edit().putBoolean(KEY_HAS_RATED_APP, true).apply()
    }

    fun markRatePromptShownNow() {
        prefs.edit().putLong(KEY_LAST_RATE_PROMPT_MS, System.currentTimeMillis()).apply()
    }

    fun shouldShowSmartRatePrompt(): Boolean {
        if (hasRatedApp()) return false
        val count = getSuccessfulActionCount()
        if (count < SMART_RATE_MIN_ACTIONS) return false
        val lastShown = prefs.getLong(KEY_LAST_RATE_PROMPT_MS, 0L)
        if (lastShown == 0L) return true
        return (System.currentTimeMillis() - lastShown) >= SMART_RATE_COOLDOWN_MS
    }

    fun clearProfile() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "wa_powerkit_profile_prefs"
        private const val KEY_DISPLAY_NAME = "key_display_name"
        private const val KEY_AVATAR_ID = "key_avatar_id"
        private const val KEY_ONBOARDING_COMPLETED = "key_onboarding_completed"
        private const val KEY_IS_DARK_MODE = "key_is_dark_mode"
        private const val KEY_STATUS_FOLDER_URI = "key_status_folder_uri"
        private const val KEY_PREFERRED_WHATSAPP = "key_preferred_whatsapp"
        private const val KEY_APP_LOCK_ENABLED = "key_app_lock_enabled"
        private const val KEY_APP_LOCK_PIN = "key_app_lock_pin"
        private const val KEY_BIOMETRIC_ENABLED = "key_biometric_enabled"
        private const val KEY_DIRECT_CHAT_HISTORY = "key_direct_chat_history"
        private const val KEY_CUSTOM_AVATAR_PATH = "key_custom_avatar_path"
        private const val KEY_SUCCESS_ACTION_COUNT = "key_success_action_count"
        private const val KEY_HAS_RATED_APP = "key_has_rated_app"
        private const val KEY_LAST_RATE_PROMPT_MS = "key_last_rate_prompt_ms"
        private const val MAX_CHAT_HISTORY = 10
        private const val SMART_RATE_MIN_ACTIONS = 3
        private const val SMART_RATE_COOLDOWN_MS = 3L * 24L * 60L * 60L * 1000L
    }
}
