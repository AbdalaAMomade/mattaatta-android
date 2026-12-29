package com.mattaatta.tts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

data class ManufacturerBgGuide(
    val brandLabel: String,
    val isAggressiveOem: Boolean,
    val steps: List<String>
)

/**
 * Auxilia a abertura das definições de arranque automático (Auto-start) e bateria
 * em fabricantes que bloqueiam serviços em segundo plano e BroadcastReceivers (SMS_RECEIVED),
 * especialmente Tecno / Infinix / Itel (Transsion HiOS/XOS).
 */
object BackgroundAutostartHelper {

    fun getGuide(): ManufacturerBgGuide {
        val mfr = Build.MANUFACTURER.orEmpty().lowercase(Locale.ROOT)
        val brand = Build.BRAND.orEmpty().lowercase(Locale.ROOT)
        val id = "$mfr $brand"

        return when {
            id.contains("tecno") || id.contains("infinix") || id.contains("itel") || id.contains("transsion") -> {
                ManufacturerBgGuide(
                    brandLabel = "Tecno / Infinix / Itel (HiOS/XOS)",
                    isAggressiveOem = true,
                    steps = listOf(
                        "1. Phone Master → Ferramentas → Auto-início (Auto-start) → Ative Mattaatta.",
                        "2. Definições → Bateria → Uso de bateria da app → Mattaatta → Sem restrições.",
                        "3. Ecrã de Apps Recentes → Puxe para baixo / toque no cadeado em Mattaatta."
                    )
                )
            }
            id.contains("xiaomi") || id.contains("redmi") || id.contains("poco") -> {
                ManufacturerBgGuide(
                    brandLabel = "Xiaomi / Redmi / POCO",
                    isAggressiveOem = true,
                    steps = listOf(
                        "1. Segurança → Permissões → Início automático → Ative Mattaatta.",
                        "2. Definições → Apps → Mattaatta → Poupança de bateria → Sem restrições.",
                        "3. Ecrã de Apps Recentes → Toque longo e clique no cadeado."
                    )
                )
            }
            id.contains("samsung") -> {
                ManufacturerBgGuide(
                    brandLabel = "Samsung (One UI)",
                    isAggressiveOem = true,
                    steps = listOf(
                        "1. Definições → Cuidado do aparelho → Bateria → Limites em 2.º plano.",
                        "2. Confirme que Mattaatta NÃO está em 'Suspensão' nem 'Suspensão profunda'.",
                        "3. Em Apps → Mattaatta → Bateria → Sem restrições."
                    )
                )
            }
            else -> {
                ManufacturerBgGuide(
                    brandLabel = Build.MANUFACTURER.ifBlank { "Android" },
                    isAggressiveOem = false,
                    steps = listOf(
                        "1. Definições → Apps → Mattaatta → Bateria → Sem restrições.",
                        "2. Confirme que o arranque automático em 2.º plano está permitido."
                    )
                )
            }
        }
    }

    private fun candidateIntents(): List<Intent> = listOf(
        // Transsion (Tecno / Infinix / Itel - HiOS / XOS Phone Master)
        Intent().setComponent(ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity")),
        Intent().setComponent(ComponentName("com.transsion.phonemaster", "com.transsion.phonemaster.autostart.AutoStartActivity")),
        Intent().setComponent(ComponentName("com.transsion.phonemaster", "com.transsion.phonemaster.MainActivity")),
        Intent().setComponent(ComponentName("com.itel.phonemaster", "com.itel.phonemaster.MainActivity")),
        // Xiaomi / Redmi / POCO
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        // Oppo / Realme / OnePlus
        Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
        Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")),
        // Vivo
        Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"))
    )

    fun openAutostartSettings(context: Context): Boolean {
        val pm = context.packageManager
        for (intent in candidateIntents()) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(pm) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {}
        }
        return openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
