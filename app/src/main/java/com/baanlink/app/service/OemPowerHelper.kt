package com.baanlink.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

enum class OemVendor {
    HONOR,
    HUAWEI,
    XIAOMI,
    OPPO_REALME_ONEPLUS,
    VIVO,
    SAMSUNG,
    TRANSSION_TECNO_INFINIX_ITEL,
    ASUS,
    SONY,
    LENOVO_ZTE_MEIZU,
    STANDARD_ANDROID
}

data class OemStandbyProfile(
    val vendor: OemVendor,
    val brandDisplayName: String,
    val needsExtraOemStep: Boolean,
    val actionButtonLabel: String,
    val summaryReason: String,
    val stepsThai: List<String>
)

/**
 * Comprehensive Thailand-market Android OEM background-standby detector & settings launcher
 * covering 15 years of International, Chinese, and Local/Budget brands sold in Thailand:
 * HONOR, HUAWEI, Xiaomi/Redmi/POCO, OPPO/realme/OnePlus, vivo/iQOO, Samsung,
 * TECNO/Infinix/itel (Transsion), ASUS, Sony, Lenovo/ZTE/nubia/Meizu,
 * Google Pixel, Motorola, Nokia/HMD, Nothing, Wiko, Sharp, HTC, LG, AIS LAVA, True SMART, dtac.
 */
object OemPowerHelper {

    fun currentDeviceProfile(): OemStandbyProfile =
        detectProfile(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())

    fun detectProfile(manufacturer: String, brand: String): OemStandbyProfile {
        val m = "$manufacturer $brand".lowercase()
        return when {
            "honor" in m || "hihonor" in m -> OemStandbyProfile(
                vendor = OemVendor.HONOR,
                brandDisplayName = "HONOR (MagicOS)",
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า การเปิดใช้แอป (HONOR)",
                summaryReason = "MagicOS จะปิดแอปทันทีเมื่อปัดเคลียร์ หากยังเปิด \"จัดการอัตโนมัติ\" ไว้",
                stepsThai = listOf(
                    "หาชื่อ BaanLink แล้วปิดสวิตช์ \"จัดการอัตโนมัติ\"",
                    "เปิดให้ครบทั้ง 3 ข้อ: เปิดอัตโนมัติ, เปิดรอง, ทำงานในพื้นหลัง",
                    "ในหน้าแอปที่เปิดล่าสุด (Recents) ลากการ์ด BaanLink ลงเพื่อล็อกรูปแม่กุญแจ"
                )
            )
            "huawei" in m -> OemStandbyProfile(
                vendor = OemVendor.HUAWEI,
                brandDisplayName = "HUAWEI (EMUI)",
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า การเปิดใช้แอป (HUAWEI)",
                summaryReason = "EMUI จะหยุดการทำงานเบื้องหลังเมื่อปิดจอหรือปัดเคลียร์แอป",
                stepsThai = listOf(
                    "หาชื่อ BaanLink แล้วปิด \"จัดการอัตโนมัติ\"",
                    "เปิดครบทั้ง 3 สวิตช์ (เปิดอัตโนมัติ / เปิดรอง / ทำงานเบื้องหลัง)",
                    "ล็อกการ์ด BaanLink ในหน้าแอปที่เปิดล่าสุด"
                )
            )
            "xiaomi" in m || "redmi" in m || "poco" in m -> OemStandbyProfile(
                vendor = OemVendor.XIAOMI,
                brandDisplayName = "Xiaomi / Redmi / POCO",
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า เริ่มต้นอัตโนมัติ (Xiaomi)",
                summaryReason = "HyperOS / MIUI ปิดการตื่นอัตโนมัติและจำกัดแบตเป็นค่าเริ่มต้น",
                stepsThai = listOf(
                    "เปิด \"เริ่มต้นอัตโนมัติ (Autostart)\" ให้ BaanLink",
                    "ไปที่ แบตเตอรี่ (Battery saver) ของแอป แล้วเลือก \"ไม่จำกัด (No restrictions)\"",
                    "กดค้างที่การ์ด BaanLink ในหน้าแอปที่เปิดล่าสุด แล้วแตะรูปแม่กุญแจ"
                )
            )
            "oppo" in m || "realme" in m || "oneplus" in m -> OemStandbyProfile(
                vendor = OemVendor.OPPO_REALME_ONEPLUS,
                brandDisplayName = when {
                    "oneplus" in m -> "OnePlus"
                    "realme" in m -> "realme"
                    else -> "OPPO"
                },
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า อนุญาตเบื้องหลัง (ColorOS)",
                summaryReason = "ColorOS จะแช่แข็งแอปตอนปิดหน้าจอและตัดการเชื่อมต่อเมื่อเคลียร์แอป",
                stepsThai = listOf(
                    "เปิด \"อนุญาตกิจกรรมเบื้องหลัง (Allow background activity)\"",
                    "เปิด \"อนุญาตการเปิดอัตโนมัติ (Allow auto-launch)\"",
                    "กดจุด 3 จุดบนการ์ด BaanLink ในหน้า Recents แล้วเลือก \"ล็อก (Lock)\""
                )
            )
            "vivo" in m || "iqoo" in m -> OemStandbyProfile(
                vendor = OemVendor.VIVO,
                brandDisplayName = if ("iqoo" in m) "iQOO" else "vivo",
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า อนุญาตเบื้องหลัง (vivo)",
                summaryReason = "Funtouch OS จำกัดการใช้พลังงานเบื้องหลังสูงเป็นค่าเริ่มต้น",
                stepsThai = listOf(
                    "เปิด \"เริ่มต้นอัตโนมัติ (Autostart)\" ให้ BaanLink",
                    "อนุญาต \"ใช้พลังงานเบื้องหลังสูง (High background power consumption)\"",
                    "ล็อกการ์ด BaanLink ในหน้าแอปที่เปิดล่าสุด"
                )
            )
            "tecno" in m || "infinix" in m || "itel" in m || "transsion" in m -> OemStandbyProfile(
                vendor = OemVendor.TRANSSION_TECNO_INFINIX_ITEL,
                brandDisplayName = when {
                    "infinix" in m -> "Infinix (XOS)"
                    "itel" in m -> "itel"
                    else -> "TECNO (HiOS)"
                },
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า จัดการเปิดอัตโนมัติ (HiOS/XOS)",
                summaryReason = "Phone Master บน TECNO / Infinix / itel จะหยุดแอปเบื้องหลังและปิดบลูทูธเมื่อหน้าจอดับ",
                stepsThai = listOf(
                    "เปิดอนุญาต \"เปิดอัตโนมัติ (Auto-start)\" ให้ BaanLink ใน Phone Master",
                    "ไปที่ ข้อมูลแอป BaanLink → แบตเตอรี่ → เลือก \"ไม่จำกัด (Unrestricted)\"",
                    "ล็อกการ์ด BaanLink ในหน้าแอปที่เปิดล่าสุด"
                )
            )
            "asus" in m -> OemStandbyProfile(
                vendor = OemVendor.ASUS,
                brandDisplayName = "ASUS (ZenUI / ROG)",
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า Auto-start Manager (ASUS)",
                summaryReason = "ASUS Mobile Manager ปิดการเริ่มทำงานเบื้องหลังอัตโนมัติเป็นค่าเริ่มต้น",
                stepsThai = listOf(
                    "เปิดอนุญาต BaanLink ในเมนู \"Auto-start Manager\"",
                    "ตั้งค่าแบตเตอรี่ของแอปเป็น \"ไม่จำกัด (Unrestricted)\""
                )
            )
            "sony" in m -> OemStandbyProfile(
                vendor = OemVendor.SONY,
                brandDisplayName = "Sony Xperia",
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า แบตเตอรี่ของแอป (Xperia)",
                summaryReason = "โหมด STAMINA บน Xperia จะระงับการสแกนเบื้องหลังเมื่อแบตลดลง",
                stepsThai = listOf(
                    "ตั้งค่าแบตเตอรี่ของ BaanLink เป็น \"ไม่จำกัด (Unrestricted)\"",
                    "หากใช้โหมด STAMINA ให้ยกเว้น BaanLink ออกจากรายการประหยัดไฟ"
                )
            )
            "lenovo" in m || "zte" in m || "nubia" in m || "meizu" in m -> OemStandbyProfile(
                vendor = OemVendor.LENOVO_ZTE_MEIZU,
                brandDisplayName = manufacturer.ifBlank { brand }.ifBlank { "Android" },
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า แบตเตอรี่และเบื้องหลัง",
                summaryReason = "ระบบจัดการพลังงานของเครื่องรุ่นนี้อาจหยุดแอปเมื่อปัดเคลียร์หรือจอดับนาน",
                stepsThai = listOf(
                    "ตั้งค่าแบตเตอรี่ของ BaanLink เป็น \"ไม่จำกัด / ไม่อนุญาตให้พักแอป\"",
                    "เปิดสิทธิ์ \"เริ่มต้นอัตโนมัติ (Autostart)\" หากมีในหน้าตั้งค่าเครื่อง"
                )
            )
            "samsung" in m -> OemStandbyProfile(
                vendor = OemVendor.SAMSUNG,
                brandDisplayName = "Samsung (One UI)",
                needsExtraOemStep = true,
                actionButtonLabel = "เปิดหน้า แบตเตอรี่ของแอป (Samsung)",
                summaryReason = "One UI อาจย้ายแอปเข้าหมวดพักการทำงานหากไม่ได้เปิดหน้าแอปหลายวัน",
                stepsThai = listOf(
                    "แตะเมนู \"แบตเตอรี่ (Battery)\" แล้วเลือก \"ไม่จำกัด (Unrestricted)\"",
                    "หลีกเลี่ยงการเพิ่ม BaanLink ลงในรายการ \"แอปที่พักการทำงาน (Sleeping apps)\""
                )
            )
            else -> OemStandbyProfile(
                vendor = OemVendor.STANDARD_ANDROID,
                brandDisplayName = manufacturer.ifBlank { brand }.ifBlank { "Android" },
                needsExtraOemStep = false,
                actionButtonLabel = "เปิดหน้าข้อมูลแอป",
                summaryReason = "เครื่องรุ่นนี้ใช้มาตรฐาน Android (เช่น Pixel, Motorola, Nokia, Nothing, Wiko, Local Brand) แค่กดอนุญาตปุ่มด้านบนก็พร้อมทำงานตลอดเวลาแล้ว",
                stepsThai = listOf(
                    "กดปุ่ม \"อนุญาตทำงานเบื้องหลัง\" ด้านบนให้ขึ้นเครื่องหมายถูกสีเขียว"
                )
            )
        }
    }

    /**
     * Launches the closest OEM-specific autostart/background settings page, falling back cleanly
     * to the app's own Android App Details settings screen if the ROM hides internal activities.
     */
    fun openOemStandbySettings(context: Context): Boolean {
        val profile = currentDeviceProfile()
        val candidates = buildCandidateIntents(context, profile.vendor)
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val resolved = context.packageManager.resolveActivity(intent, 0)
                if (resolved != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {
            }
        }
        return openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildCandidateIntents(context: Context, vendor: OemVendor): List<Intent> {
        val pkg = context.packageName
        return when (vendor) {
            OemVendor.HONOR -> listOf(
                componentIntent("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                componentIntent("com.hihonor.systemmanager", "com.hihonor.systemmanager.optimize.process.ProtectActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity")
            )
            OemVendor.HUAWEI -> listOf(
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
            )
            OemVendor.XIAOMI -> listOf(
                componentIntent("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
                componentIntent("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity").apply {
                    putExtra("package_name", pkg)
                    putExtra("package_label", "BaanLink")
                }
            )
            OemVendor.OPPO_REALME_ONEPLUS -> listOf(
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                componentIntent("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"),
                componentIntent("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                componentIntent("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
            )
            OemVendor.VIVO -> listOf(
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                componentIntent("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                componentIntent("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity")
            )
            OemVendor.TRANSSION_TECNO_INFINIX_ITEL -> listOf(
                componentIntent("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
                componentIntent("com.transsion.phonemaster", "com.transsion.phonemaster.autostart.AutoStartActivity"),
                componentIntent("com.itel.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            )
            OemVendor.ASUS -> listOf(
                componentIntent("com.asus.mobilemanager", "com.asus.mobilemanager.powersaver.PowerSaverSettings"),
                componentIntent("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
                componentIntent("com.asus.mobilemanager", "com.asus.mobilemanager.MainActivity")
            )
            OemVendor.SAMSUNG -> listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")),
                componentIntent("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                componentIntent("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")
            )
            OemVendor.SONY,
            OemVendor.LENOVO_ZTE_MEIZU,
            OemVendor.STANDARD_ANDROID -> listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            )
        }
    }

    private fun componentIntent(pkg: String, cls: String): Intent =
        Intent().setComponent(ComponentName(pkg, cls))
}
