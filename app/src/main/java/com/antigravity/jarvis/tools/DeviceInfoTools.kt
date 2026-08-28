package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceInfoTools(private val context: Context) {

    fun getFullDeviceSummary(): String {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        val brand = Build.BRAND.replaceFirstChar { it.uppercase() }
        val androidVersion = Build.VERSION.RELEASE
        val sdkInt = Build.VERSION.SDK_INT
        val batteryInfo = getBatteryStatus()
        val networkInfo = getNetworkType()
        val memoryInfo = getFreeStorage()
        val now = SimpleDateFormat("dd.MM.yyyy HH:mm (EEEE)", Locale("ru")).format(Date())

        return """
            Устройство: $manufacturer $model ($brand)
            Операционная система: Android $androidVersion (API level $sdkInt)
            $batteryInfo
            Подключение к сети: $networkInfo
            Хранилище: $memoryInfo
            Текущее время: $now
        """.trimIndent()
    }

    fun getDeviceModelName(): String {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        return "$manufacturer $model (Android ${Build.VERSION.RELEASE})"
    }

    private fun getBatteryStatus(): String {
        return try {
            val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = context.registerReceiver(null, ifilter)
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

            val pct = if (level >= 0 && scale > 0) (level * 100 / scale.toFloat()).toInt() else 0
            val chargeState = if (isCharging) "заряжается ⚡" else "работает от батареи"
            "Заряд батареи: $pct% ($chargeState)"
        } catch (_: Exception) {
            "Заряд батареи: неизвестно"
        }
    }

    private fun getNetworkType(): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return "Нет подключения (офлайн)"
            val caps = cm.getNetworkCapabilities(network) ?: return "Нет подключения"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Мобильный интернет (LTE/5G)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth сеть"
                else -> "Подключено"
            }
        } catch (_: Exception) {
            "Неизвестно"
        }
    }

    private fun getFreeStorage(): String {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val bytesAvailable = stat.availableBlocksLong * stat.blockSizeLong
            val bytesTotal = stat.blockCountLong * stat.blockSizeLong
            val freeGb = String.format(Locale.US, "%.1f", bytesAvailable / (1024.0 * 1024 * 1024))
            val totalGb = String.format(Locale.US, "%.1f", bytesTotal / (1024.0 * 1024 * 1024))
            "$freeGb ГБ свободно из $totalGb ГБ"
        } catch (_: Exception) {
            "Доступно"
        }
    }
}
