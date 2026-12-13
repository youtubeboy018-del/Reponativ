package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.DeviceQuotaGuard
import com.example.engine.PremiumActivationResult
import com.example.engine.PremiumPlanManager
import com.example.engine.SubscriptionState
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private val Context.studioDataStore by preferencesDataStore(name = "hopenative_prefs")

class StudioPreferences(private val context: Context) {

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val languageKey = stringPreferencesKey("app_language")
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val premiumActivatedAtKey = longPreferencesKey("sub_activated_at_ms")
    private val premiumExpiresAtKey = longPreferencesKey("sub_expires_at_ms")
    private val freeProjectsCreatedKey = intPreferencesKey("sub_free_projects_created")
    private val freeExportsUsedKey = intPreferencesKey("sub_free_exports_used")
    private val premiumProjectsUsedKey = intPreferencesKey("sub_premium_projects_used")
    private val premiumExportsUsedKey = intPreferencesKey("sub_premium_exports_used")
    private val hasEverHadPremiumKey = booleanPreferencesKey("sub_had_premium")
    private val lastKnownTimeKey = longPreferencesKey("sub_last_known_time_ms")
    private val usedKeyDigestsKey = stringPreferencesKey("sub_used_key_digests")
    private val subIntegrityMacKey = stringPreferencesKey("sub_integrity_mac")

    val languageFlow: Flow<AppLanguage> = context.studioDataStore.data.map { prefs ->
        when (prefs[languageKey]) {
            AppLanguage.BN.name -> AppLanguage.BN
            else -> AppLanguage.EN
        }
    }

    val themeModeFlow: Flow<ThemeMode> = context.studioDataStore.data.map { prefs ->
        when (prefs[themeModeKey]) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.SYSTEM.name -> ThemeMode.SYSTEM
            else -> ThemeMode.DARK
        }
    }

    val subscriptionFlow: Flow<SubscriptionState> = context.studioDataStore.data.map { prefs ->
        parseSubscriptionState(prefs)
    }

    suspend fun getSubscriptionSnapshot(): SubscriptionState {
        val prefs = context.studioDataStore.data.first()
        return parseSubscriptionState(prefs)
    }

    suspend fun recordMonotonicClock(nowMs: Long = System.currentTimeMillis()): SubscriptionState {
        var latest = SubscriptionState()
        val localBaseline = getSubscriptionSnapshot()
        val localMerged = DeviceQuotaGuard.loadLocalAndSharedRecords(context, localBaseline)

        context.studioDataStore.edit { prefs ->
            val current = parseSubscriptionState(prefs).mergeWith(localMerged)
            val monotonic = maxOf(nowMs, current.lastKnownTimeMs)
            latest = if (monotonic != current.lastKnownTimeMs || current != parseSubscriptionState(prefs)) {
                val updated = current.copy(lastKnownTimeMs = monotonic)
                writeSubscriptionState(prefs, updated)
                updated
            } else {
                current
            }
        }
        DeviceQuotaGuard.saveLocalAndSharedRecords(context, latest)
        return latest
    }

    suspend fun syncWithRemoteDeviceLedger(nowMs: Long = System.currentTimeMillis()): SubscriptionState {
        val local = recordMonotonicClock(nowMs)
        val remoteMerged = DeviceQuotaGuard.pullRemoteDeviceRecord(context, local)
        var finalState = local
        if (remoteMerged != local) {
            context.studioDataStore.edit { prefs ->
                val current = parseSubscriptionState(prefs).mergeWith(remoteMerged)
                val updated = current.copy(lastKnownTimeMs = maxOf(nowMs, current.lastKnownTimeMs))
                writeSubscriptionState(prefs, updated)
                finalState = updated
            }
            DeviceQuotaGuard.saveLocalAndSharedRecords(context, finalState)
        } else if (
            finalState.freeProjectsCreatedEver > 0 ||
            finalState.freeExportsUsed > 0 ||
            finalState.hasEverHadPremium
        ) {
            syncScope.launch { DeviceQuotaGuard.pushRemoteDeviceRecord(context, finalState) }
        }
        return finalState
    }

    suspend fun activateWithSecretKey(
        rawKey: String,
        nowMs: Long = System.currentTimeMillis()
    ): PremiumActivationResult {
        val normalized = PremiumPlanManager.normalizeKeyInput(rawKey)
        if (!PremiumPlanManager.isSecretKeyValid(normalized, nowMs = nowMs)) {
            return PremiumActivationResult.InvalidOrExpiredKey
        }
        val digest = PremiumPlanManager.hashKeyDigest(normalized)
        var outcome: PremiumActivationResult = PremiumActivationResult.InvalidOrExpiredKey
        var savedState: SubscriptionState? = null
        context.studioDataStore.edit { prefs ->
            val current = parseSubscriptionState(prefs)
            val effectiveNow = maxOf(nowMs, current.lastKnownTimeMs)
            if (!current.canActivateNewPremiumCycle(effectiveNow)) {
                outcome = PremiumActivationResult.AlreadyActiveInCycle
                return@edit
            }
            val existingDigests = prefs[usedKeyDigestsKey]
                ?.split(',')
                ?.filter { it.isNotBlank() }
                .orEmpty()
            if (digest in existingDigests) {
                outcome = PremiumActivationResult.KeyAlreadyUsed
                return@edit
            }
            val expiresAt = effectiveNow + PremiumPlanManager.PREMIUM_DURATION_MS
            val updated = current.copy(
                premiumActivatedAtMs = effectiveNow,
                premiumExpiresAtMs = expiresAt,
                premiumProjectsUsed = 0,
                premiumExportsUsed = 0,
                hasEverHadPremium = true,
                lastKnownTimeMs = effectiveNow
            )
            writeSubscriptionState(prefs, updated)
            prefs[usedKeyDigestsKey] = (existingDigests + digest).takeLast(20).joinToString(",")
            savedState = updated
            outcome = PremiumActivationResult.Activated(expiresAt)
        }
        savedState?.let { st ->
            DeviceQuotaGuard.saveLocalAndSharedRecords(context, st)
            syncScope.launch { DeviceQuotaGuard.pushRemoteDeviceRecord(context, st) }
        }
        return outcome
    }

    suspend fun incrementProjectsCreated(
        newTotalProjects: Int,
        nowMs: Long = System.currentTimeMillis()
    ) {
        var savedState: SubscriptionState? = null
        context.studioDataStore.edit { prefs ->
            val current = parseSubscriptionState(prefs)
            val effectiveNow = maxOf(nowMs, current.lastKnownTimeMs)
            val updated = if (current.isPremiumTimeActive(effectiveNow)) {
                current.copy(
                    premiumProjectsUsed = (current.premiumProjectsUsed + 1).coerceAtLeast(1),
                    lastKnownTimeMs = effectiveNow
                )
            } else {
                current.copy(
                    freeProjectsCreatedEver = maxOf(current.freeProjectsCreatedEver + 1, newTotalProjects),
                    lastKnownTimeMs = effectiveNow
                )
            }
            writeSubscriptionState(prefs, updated)
            savedState = updated
        }
        savedState?.let { st ->
            DeviceQuotaGuard.saveLocalAndSharedRecords(context, st)
            syncScope.launch { DeviceQuotaGuard.pushRemoteDeviceRecord(context, st) }
        }
    }

    suspend fun incrementExportsUsed(nowMs: Long = System.currentTimeMillis()) {
        var savedState: SubscriptionState? = null
        context.studioDataStore.edit { prefs ->
            val current = parseSubscriptionState(prefs)
            val effectiveNow = maxOf(nowMs, current.lastKnownTimeMs)
            val updated = if (current.isPremiumTimeActive(effectiveNow)) {
                current.copy(
                    premiumExportsUsed = (current.premiumExportsUsed + 1).coerceAtLeast(1),
                    lastKnownTimeMs = effectiveNow
                )
            } else {
                current.copy(
                    freeExportsUsed = (current.freeExportsUsed + 1).coerceAtLeast(1),
                    lastKnownTimeMs = effectiveNow
                )
            }
            writeSubscriptionState(prefs, updated)
            savedState = updated
        }
        savedState?.let { st ->
            DeviceQuotaGuard.saveLocalAndSharedRecords(context, st)
            syncScope.launch { DeviceQuotaGuard.pushRemoteDeviceRecord(context, st) }
        }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.studioDataStore.edit { prefs ->
            prefs[languageKey] = language.name
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.studioDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.name
        }
    }

    private fun parseSubscriptionState(prefs: androidx.datastore.preferences.core.Preferences): SubscriptionState {
        val activated = prefs[premiumActivatedAtKey] ?: 0L
        val expires = prefs[premiumExpiresAtKey] ?: 0L
        val projectsEver = (prefs[freeProjectsCreatedKey] ?: 0).coerceAtLeast(0)
        val exports = (prefs[freeExportsUsedKey] ?: 0).coerceAtLeast(0)
        val premProjects = (prefs[premiumProjectsUsedKey] ?: 0).coerceAtLeast(0)
        val premExports = (prefs[premiumExportsUsedKey] ?: 0).coerceAtLeast(0)
        val hadPremium = prefs[hasEverHadPremiumKey] ?: false
        val lastClock = prefs[lastKnownTimeKey] ?: 0L
        val storedMac = prefs[subIntegrityMacKey].orEmpty()

        val hasData = activated != 0L || expires != 0L || projectsEver != 0 ||
            exports != 0 || premProjects != 0 || premExports != 0 || hadPremium || lastClock != 0L
        if (!hasData) {
            return SubscriptionState()
        }
        val expectedMac = computeIntegrityMac(activated, expires, projectsEver, exports, premProjects, premExports, hadPremium, lastClock)
        val legacyMac = computeLegacyIntegrityMac(activated, expires, projectsEver, exports, hadPremium, lastClock)
        val isLegacyMigrated = prefs[premiumProjectsUsedKey] == null && prefs[premiumExportsUsedKey] == null &&
            storedMac.isNotEmpty() && MessageDigest.isEqual(
                storedMac.toByteArray(Charsets.UTF_8),
                legacyMac.toByteArray(Charsets.UTF_8)
            )
        val valid = isLegacyMigrated || (
            storedMac.isNotEmpty() && MessageDigest.isEqual(
                storedMac.toByteArray(Charsets.UTF_8),
                expectedMac.toByteArray(Charsets.UTF_8)
            )
        )
        return if (valid) {
            SubscriptionState(
                premiumActivatedAtMs = activated,
                premiumExpiresAtMs = expires,
                freeProjectsCreatedEver = projectsEver,
                freeExportsUsed = exports,
                premiumProjectsUsed = premProjects,
                premiumExportsUsed = premExports,
                hasEverHadPremium = hadPremium,
                lastKnownTimeMs = lastClock
            )
        } else {
            // Fail closed on tampered local preferences
            SubscriptionState(
                freeProjectsCreatedEver = projectsEver.coerceAtLeast(PremiumPlanManager.MAX_FREE_PROJECTS),
                freeExportsUsed = exports.coerceAtLeast(PremiumPlanManager.MAX_FREE_EXPORTS),
                premiumProjectsUsed = premProjects.coerceAtLeast(PremiumPlanManager.MAX_PREMIUM_PROJECTS),
                premiumExportsUsed = premExports.coerceAtLeast(PremiumPlanManager.MAX_PREMIUM_EXPORTS),
                hasEverHadPremium = hadPremium,
                lastKnownTimeMs = System.currentTimeMillis()
            )
        }
    }

    private fun writeSubscriptionState(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        state: SubscriptionState
    ) {
        prefs[premiumActivatedAtKey] = state.premiumActivatedAtMs
        prefs[premiumExpiresAtKey] = state.premiumExpiresAtMs
        prefs[freeProjectsCreatedKey] = state.freeProjectsCreatedEver
        prefs[freeExportsUsedKey] = state.freeExportsUsed
        prefs[premiumProjectsUsedKey] = state.premiumProjectsUsed
        prefs[premiumExportsUsedKey] = state.premiumExportsUsed
        prefs[hasEverHadPremiumKey] = state.hasEverHadPremium
        prefs[lastKnownTimeKey] = state.lastKnownTimeMs
        prefs[subIntegrityMacKey] = computeIntegrityMac(
            state.premiumActivatedAtMs,
            state.premiumExpiresAtMs,
            state.freeProjectsCreatedEver,
            state.freeExportsUsed,
            state.premiumProjectsUsed,
            state.premiumExportsUsed,
            state.hasEverHadPremium,
            state.lastKnownTimeMs
        )
    }

    private fun computeIntegrityMac(
        activatedAtMs: Long,
        expiresAtMs: Long,
        freeProjectsCreatedEver: Int,
        freeExportsUsed: Int,
        premiumProjectsUsed: Int,
        premiumExportsUsed: Int,
        hasEverHadPremium: Boolean,
        lastKnownTimeMs: Long
    ): String {
        val keySeed = "${context.packageName}|FaysalNativePlanSeal|2026".toByteArray(Charsets.UTF_8)
        val payload = "$activatedAtMs|$expiresAtMs|$freeProjectsCreatedEver|$freeExportsUsed|$premiumProjectsUsed|$premiumExportsUsed|$hasEverHadPremium|$lastKnownTimeMs"
            .toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(keySeed, "HmacSHA256"))
            doFinal(payload)
        }
        return mac.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }.take(32)
    }

    private fun computeLegacyIntegrityMac(
        activatedAtMs: Long,
        expiresAtMs: Long,
        freeProjectsCreatedEver: Int,
        freeExportsUsed: Int,
        hasEverHadPremium: Boolean,
        lastKnownTimeMs: Long
    ): String {
        val keySeed = "${context.packageName}|FaysalNativePlanSeal|2026".toByteArray(Charsets.UTF_8)
        val payload = "$activatedAtMs|$expiresAtMs|$freeProjectsCreatedEver|$freeExportsUsed|$hasEverHadPremium|$lastKnownTimeMs"
            .toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(keySeed, "HmacSHA256"))
            doFinal(payload)
        }
        return mac.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }.take(32)
    }
}
