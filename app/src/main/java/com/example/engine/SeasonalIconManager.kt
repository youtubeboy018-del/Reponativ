package com.example.engine

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import java.util.Calendar

enum class AppSeason(
    val aliasSuffix: String,
    val labelEn: String,
    val labelBn: String
) {
    WINTER(".MainActivityWinter", "Winterland", "উইন্টারল্যান্ড"),
    SPRING(".MainActivitySpring", "Spring Bloom", "বসন্ত"),
    SUMMER(".MainActivitySummer", "Summer Wave", "গ্রীষ্ম"),
    AUTUMN(".MainActivityAutumn", "Autumn Gold", "শরৎ")
}

object SeasonalIconManager {

    fun currentSeason(calendar: Calendar = Calendar.getInstance()): AppSeason =
        seasonForMonth(calendar.get(Calendar.MONTH))

    /**
     * Maps [Calendar.MONTH] (0 = January .. 11 = December) to one of the four seasons.
     */
    fun seasonForMonth(calendarMonth: Int): AppSeason = when (calendarMonth) {
        Calendar.DECEMBER, Calendar.JANUARY, Calendar.FEBRUARY -> AppSeason.WINTER
        Calendar.MARCH, Calendar.APRIL, Calendar.MAY -> AppSeason.SPRING
        Calendar.JUNE, Calendar.JULY, Calendar.AUGUST -> AppSeason.SUMMER
        else -> AppSeason.AUTUMN
    }

    /**
     * Ensures only the active season's launcher alias is enabled.
     * Safe to call on every app startup; only invokes PackageManager when a state change is needed.
     */
    fun syncLauncherIconWithSeason(
        context: Context,
        targetSeason: AppSeason = currentSeason()
    ) {
        val pm = context.packageManager
        val pkg = context.packageName
        val targetComponent = ComponentName(pkg, "$pkg${targetSeason.aliasSuffix}")

        runCatching {
            val targetState = pm.getComponentEnabledSetting(targetComponent)
            if (targetState != PackageManager.COMPONENT_ENABLED_STATE_ENABLED &&
                !(targetSeason == AppSeason.WINTER && targetState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            ) {
                pm.setComponentEnabledSetting(
                    targetComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }

            AppSeason.entries.forEach { season ->
                if (season == targetSeason) return@forEach
                val aliasComponent = ComponentName(pkg, "$pkg${season.aliasSuffix}")
                val curState = pm.getComponentEnabledSetting(aliasComponent)
                val shouldDisable = curState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (season == AppSeason.WINTER && curState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                if (shouldDisable) {
                    pm.setComponentEnabledSetting(
                        aliasComponent,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }
}
