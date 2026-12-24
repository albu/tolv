package app.tolv.android

import android.content.Context

object ProfileRepository {

    private const val PREFS_NAME = "tolv_profile_prefs"
    internal const val LEGACY_PREFS_NAME = "fatguy_profile_prefs"
    internal const val LEGACY_SCALE_PREFS_NAME = "fatguy_scale_prefs"
    private const val KEY_CONFIGURED = "is_configured"
    private const val KEY_NAME = "name"
    private const val KEY_HEIGHT_CM = "height_cm"
    private const val KEY_AGE = "age"
    private const val KEY_IS_MALE = "is_male"
    private const val KEY_MIN_WEIGHT_KG = "min_weight_kg"
    private const val KEY_MAX_WEIGHT_KG = "max_weight_kg"
    private const val KEY_VO2_MAX = "vo2_max"
    private const val KEY_RESTING_HR = "resting_hr"

    val DEFAULT_PROFILE = UserProfile(
        name = "Athlete",
        heightCm = 175.0,
        age = 30,
        isMale = true,
        minWeightKg = 40.0,
        maxWeightKg = 150.0,
        vo2Max = 40.0,
        restingHr = 60.0
    )

    @Suppress("UNCHECKED_CAST")
    fun migrateLegacyPrefsIfNeeded(context: Context) {
        val targetPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val legacyPrefs = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        val legacyEntries = legacyPrefs.all
        if (targetPrefs.all.isEmpty() && legacyEntries.isNotEmpty()) {
            val editor = targetPrefs.edit()
            for ((key, value) in legacyEntries) {
                when (value) {
                    is Boolean -> editor.putBoolean(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is String -> editor.putString(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            if (editor.commit()) {
                context.deleteSharedPreferences(LEGACY_PREFS_NAME)
            }
        } else if (legacyEntries.isNotEmpty()) {
            context.deleteSharedPreferences(LEGACY_PREFS_NAME)
        }
        try {
            context.deleteSharedPreferences(LEGACY_SCALE_PREFS_NAME)
        } catch (_: Exception) {}
    }

    fun isConfigured(context: Context): Boolean {
        migrateLegacyPrefsIfNeeded(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_CONFIGURED, false)
    }

    fun load(context: Context, fallbackUserName: String? = null): UserProfile {
        migrateLegacyPrefsIfNeeded(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val configured = prefs.getBoolean(KEY_CONFIGURED, false)
        val savedName = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
        val resolvedName = savedName ?: fallbackUserName?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE.name
        if (!configured && savedName == null) {
            return DEFAULT_PROFILE.copy(name = resolvedName)
        }
        return UserProfile(
            name = resolvedName,
            heightCm = prefs.getFloat(KEY_HEIGHT_CM, DEFAULT_PROFILE.heightCm.toFloat()).toDouble(),
            age = prefs.getInt(KEY_AGE, DEFAULT_PROFILE.age),
            isMale = prefs.getBoolean(KEY_IS_MALE, DEFAULT_PROFILE.isMale),
            minWeightKg = prefs.getFloat(KEY_MIN_WEIGHT_KG, DEFAULT_PROFILE.minWeightKg.toFloat()).toDouble(),
            maxWeightKg = prefs.getFloat(KEY_MAX_WEIGHT_KG, DEFAULT_PROFILE.maxWeightKg.toFloat()).toDouble(),
            vo2Max = prefs.getFloat(KEY_VO2_MAX, DEFAULT_PROFILE.vo2Max.toFloat()).toDouble(),
            restingHr = prefs.getFloat(KEY_RESTING_HR, DEFAULT_PROFILE.restingHr.toFloat()).toDouble()
        )
    }

    fun save(context: Context, profile: UserProfile) {
        migrateLegacyPrefsIfNeeded(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_CONFIGURED, true)
            .putString(KEY_NAME, profile.name.ifBlank { DEFAULT_PROFILE.name })
            .putFloat(KEY_HEIGHT_CM, profile.heightCm.toFloat())
            .putInt(KEY_AGE, profile.age)
            .putBoolean(KEY_IS_MALE, profile.isMale)
            .putFloat(KEY_MIN_WEIGHT_KG, profile.minWeightKg.toFloat())
            .putFloat(KEY_MAX_WEIGHT_KG, profile.maxWeightKg.toFloat())
            .putFloat(KEY_VO2_MAX, profile.vo2Max.toFloat())
            .putFloat(KEY_RESTING_HR, profile.restingHr.toFloat())
            .apply()
    }
}
