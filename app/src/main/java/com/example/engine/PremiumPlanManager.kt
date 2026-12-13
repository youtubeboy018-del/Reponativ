package com.example.engine

import java.security.MessageDigest
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class SubscriptionState(
    val premiumActivatedAtMs: Long = 0L,
    val premiumExpiresAtMs: Long = 0L,
    val freeProjectsCreatedEver: Int = 0,
    val freeExportsUsed: Int = 0,
    val premiumProjectsUsed: Int = 0,
    val premiumExportsUsed: Int = 0,
    val hasEverHadPremium: Boolean = false,
    val lastKnownTimeMs: Long = 0L
) {
    fun isPremiumTimeActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        val effectiveNow = maxOf(nowMs, lastKnownTimeMs)
        return premiumExpiresAtMs > 0L &&
            effectiveNow < premiumExpiresAtMs &&
            effectiveNow >= premiumActivatedAtMs - 60_000L
    }

    fun isPremiumQuotaExhausted(): Boolean =
        premiumProjectsUsed >= PremiumPlanManager.MAX_PREMIUM_PROJECTS ||
            premiumExportsUsed >= PremiumPlanManager.MAX_PREMIUM_EXPORTS

    fun isPremiumActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        isPremiumTimeActive(nowMs) && !isPremiumQuotaExhausted()

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        hasEverHadPremium && !isPremiumTimeActive(nowMs)

    fun canActivateNewPremiumCycle(nowMs: Long = System.currentTimeMillis()): Boolean =
        !isPremiumActive(nowMs)

    fun remainingMillis(nowMs: Long = System.currentTimeMillis()): Long {
        if (!isPremiumTimeActive(nowMs)) return 0L
        val effectiveNow = maxOf(nowMs, lastKnownTimeMs)
        return (premiumExpiresAtMs - effectiveNow).coerceAtLeast(0L)
    }

    fun remainingProjectsOnPremium(): Int =
        (PremiumPlanManager.MAX_PREMIUM_PROJECTS - premiumProjectsUsed).coerceAtLeast(0)

    fun remainingExportsOnPremium(): Int =
        (PremiumPlanManager.MAX_PREMIUM_EXPORTS - premiumExportsUsed).coerceAtLeast(0)

    fun effectiveFreeProjectsUsed(currentProjectCount: Int): Int =
        maxOf(currentProjectCount, freeProjectsCreatedEver)

    fun remainingProjectsOnFree(currentProjectCount: Int): Int {
        if (hasEverHadPremium) return 0
        return (PremiumPlanManager.MAX_FREE_PROJECTS - effectiveFreeProjectsUsed(currentProjectCount)).coerceAtLeast(0)
    }

    fun remainingExportsOnFree(): Int {
        if (hasEverHadPremium) return 0
        return (PremiumPlanManager.MAX_FREE_EXPORTS - freeExportsUsed).coerceAtLeast(0)
    }

    fun canCreateProject(
        currentProjectCount: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (isPremiumTimeActive(nowMs)) {
            return premiumProjectsUsed < PremiumPlanManager.MAX_PREMIUM_PROJECTS
        }
        if (hasEverHadPremium) return false
        return effectiveFreeProjectsUsed(currentProjectCount) < PremiumPlanManager.MAX_FREE_PROJECTS
    }

    fun canExportBuild(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (isPremiumTimeActive(nowMs)) {
            return premiumExportsUsed < PremiumPlanManager.MAX_PREMIUM_EXPORTS
        }
        if (hasEverHadPremium) return false
        return freeExportsUsed < PremiumPlanManager.MAX_FREE_EXPORTS
    }

    fun mergeWith(other: SubscriptionState): SubscriptionState {
        val preferOtherCycle = other.premiumActivatedAtMs > this.premiumActivatedAtMs
        val sameCycle = other.premiumActivatedAtMs == this.premiumActivatedAtMs
        val mergedActivatedAt = maxOf(this.premiumActivatedAtMs, other.premiumActivatedAtMs)
        val mergedExpiresAt = when {
            preferOtherCycle -> other.premiumExpiresAtMs
            sameCycle -> maxOf(this.premiumExpiresAtMs, other.premiumExpiresAtMs)
            else -> this.premiumExpiresAtMs
        }
        val mergedPremProjects = when {
            preferOtherCycle -> other.premiumProjectsUsed
            sameCycle -> maxOf(this.premiumProjectsUsed, other.premiumProjectsUsed)
            else -> this.premiumProjectsUsed
        }
        val mergedPremExports = when {
            preferOtherCycle -> other.premiumExportsUsed
            sameCycle -> maxOf(this.premiumExportsUsed, other.premiumExportsUsed)
            else -> this.premiumExportsUsed
        }
        return SubscriptionState(
            premiumActivatedAtMs = mergedActivatedAt,
            premiumExpiresAtMs = mergedExpiresAt,
            freeProjectsCreatedEver = maxOf(this.freeProjectsCreatedEver, other.freeProjectsCreatedEver),
            freeExportsUsed = maxOf(this.freeExportsUsed, other.freeExportsUsed),
            premiumProjectsUsed = mergedPremProjects,
            premiumExportsUsed = mergedPremExports,
            hasEverHadPremium = this.hasEverHadPremium || other.hasEverHadPremium,
            lastKnownTimeMs = maxOf(this.lastKnownTimeMs, other.lastKnownTimeMs)
        )
    }
}

enum class PremiumBlockReason {
    FREE_PROJECT_LIMIT,
    FREE_EXPORT_LIMIT,
    PREMIUM_QUOTA_EXHAUSTED,
    PREMIUM_EXPIRED
}

sealed class PremiumActivationResult {
    data class Activated(val expiresAtMs: Long) : PremiumActivationResult()
    data object InvalidOrExpiredKey : PremiumActivationResult()
    data object KeyAlreadyUsed : PremiumActivationResult()
    data object AlreadyActiveInCycle : PremiumActivationResult()
}

object PremiumPlanManager {

    const val MAX_FREE_PROJECTS = 3
    const val MAX_FREE_EXPORTS = 3
    const val MAX_PREMIUM_PROJECTS = 10
    const val MAX_PREMIUM_EXPORTS = 10
    const val PREMIUM_DAYS = 7
    const val PREMIUM_DURATION_MS = 7L * 24L * 60L * 60L * 1000L
    const val KEY_WINDOW_MINUTES = 10
    const val TELEGRAM_URL = "https://t.me/developerfaysal20"
    const val TELEGRAM_DISPLAY = "t.me/developerfaysal20"

    fun normalizeKeyInput(rawKey: String): String =
        rawKey.trim().replace(Regex("""[\s\-:]"""), "")

    fun hashKeyDigest(normalizedKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("FSN_KEY|$normalizedKey".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }.take(24)
    }

    /**
     * Validates a time-bound secret key consisting of `[current time][ddMMyy]`,
     * valid for [KEY_WINDOW_MINUTES] (0..10 minutes) from key issuance.
     * Supports both 12-hour ("420" / "0420") and 24-hour ("1620" / "0420") prefixes.
     */
    fun isSecretKeyValid(
        rawKey: String,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val clean = normalizeKeyInput(rawKey)
        if (clean.length !in 9..10 || !clean.all { it.isDigit() }) {
            return false
        }

        for (offsetMin in 0..KEY_WINDOW_MINUTES) {
            val cal = Calendar.getInstance(timeZone, Locale.US).apply {
                timeInMillis = nowMs - (offsetMin * 60_000L)
            }
            val day = cal.get(Calendar.DAY_OF_MONTH)
            val month = cal.get(Calendar.MONTH) + 1
            val year2 = cal.get(Calendar.YEAR) % 100
            val datePart = String.format(Locale.US, "%02d%02d%02d", day, month, year2)

            val minute = cal.get(Calendar.MINUTE)
            val minPart = String.format(Locale.US, "%02d", minute)
            val hour24 = cal.get(Calendar.HOUR_OF_DAY)
            val hour12 = cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }

            val candidates = listOf(
                "$hour12$minPart$datePart",
                String.format(Locale.US, "%02d%s%s", hour12, minPart, datePart),
                "$hour24$minPart$datePart",
                String.format(Locale.US, "%02d%s%s", hour24, minPart, datePart)
            )
            if (clean in candidates) {
                return true
            }
        }
        return false
    }

    fun formatRemainingDuration(remainingMs: Long, isBn: Boolean): String {
        if (remainingMs <= 0L) return if (isBn) "মেয়াদ শেষ" else "Expired"
        val totalMinutes = (remainingMs / 60_000L).coerceAtLeast(1L)
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val mins = totalMinutes % 60L
        return if (isBn) {
            when {
                days > 0 -> "${days} দিন ${hours} ঘণ্টা বাকি"
                hours > 0 -> "${hours} ঘণ্টা ${mins} মিনিট বাকি"
                else -> "${mins} মিনিট বাকি"
            }
        } else {
            when {
                days > 0 -> "${days}d ${hours}h left"
                hours > 0 -> "${hours}h ${mins}m left"
                else -> "${mins}m left"
            }
        }
    }
}
