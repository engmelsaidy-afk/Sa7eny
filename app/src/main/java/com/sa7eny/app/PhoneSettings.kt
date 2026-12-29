package com.sa7eny.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

/** Opens the exact phone setting where the maker allows it, and the nearest page where not. */
object PhoneSettings {
    /** @property path the way there by hand, for phones where the shortcut does not work. */
    class Step(val title: String, val path: String, private val direct: List<Intent>, private val fallback: String) {
        fun open(c: Context) {
            if (!first(c, direct)) {
                first(c, listOf(details(c)))
                Toast.makeText(c, fallback, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun first(c: Context, tries: List<Intent>) =
        tries.any { i -> runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }

    private fun details(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))

    fun battery(c: Context) {
        first(c, listOf(Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", Uri.parse("package:${c.packageName}")), details(c)))
    }

    private fun screen(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))

    fun sleepStep(tr: Tr, maker: String = Build.MANUFACTURER.lowercase()): Step? {
        val autostart = tr("اسمح بالتشغيل التلقائي", "Allow auto start")
        val here = tr("شغّل التشغيل التلقائي من صفحة التطبيق دي", "Turn on auto start from this app page")
        return when (maker) {
            "samsung" -> {
                val care = "com.samsung.android.lool"
                Step(
                    tr("امنع سامسونج من تنويم التطبيق", "Stop Samsung putting the app to sleep"),
                    tr(
                        "في القايمة اللي هتفتح دوس + واختار صحّيني.\nلو مافتحتش: البطارية، حدود الاستخدام في الخلفية، تطبيقات لا تدخل في السكون أبدًا.",
                        "In the list that opens tap + and choose Sa7eny.\nIf it does not open: Battery, Background usage limits, Never sleeping apps.",
                    ),
                    listOf(
                        // Not documented by Samsung; 2 is the never sleeping list.
                        Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY").setPackage(care).putExtra("activity_type", 2),
                        screen(care, "com.samsung.android.sm.battery.ui.usage.CheckableAppListActivity").putExtra("activity_type", 2),
                        screen(care, "com.samsung.android.sm.battery.ui.BatteryActivity"),
                        Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
                    ),
                    tr("ارجع وافتح البطارية من إعدادات الموبايل", "Go back and open Battery in phone settings"),
                )
            }
            "xiaomi", "redmi", "poco" -> Step(
                autostart, tr("شغّل المفتاح اللي جنب صحّيني.", "Turn on the switch next to Sa7eny."),
                listOf(screen("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")), here,
            )
            "oppo", "realme", "oneplus" -> Step(
                autostart, tr("شغّل المفتاح اللي جنب صحّيني.", "Turn on the switch next to Sa7eny."),
                listOf(
                    screen("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                    screen("com.oplus.safecenter", "com.oplus.safecenter.startupapp.view.StartupAppListActivity"),
                ), here,
            )
            "vivo" -> Step(
                autostart, tr("شغّل المفتاح اللي جنب صحّيني.", "Turn on the switch next to Sa7eny."),
                listOf(screen("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")), here,
            )
            "huawei", "honor" -> Step(
                autostart, tr("خلي صحّيني يتدار يدويًا وشغّل كل الاختيارات.", "Set Sa7eny to manage manually and turn everything on."),
                listOf(screen("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")), here,
            )
            else -> null
        }
    }
}
