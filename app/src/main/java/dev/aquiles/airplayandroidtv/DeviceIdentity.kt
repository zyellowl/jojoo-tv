package dev.aquiles.airplayandroidtv

import android.content.Context
import java.util.UUID

// jojoo, 2026-12-26: use an app-specific identity on both Ethernet and Wi-Fi.
object DeviceIdentity {
    fun resolveHardwareAddress(context: Context): String = randomPersistedMac(context)
    fun pairingIdentity(hwAddr: String): String =
        UUID.nameUUIDFromBytes(hwAddr.uppercase().toByteArray()).toString()

    private fun randomPersistedMac(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(PREF_HW_ADDR, null)?.let { return it }

        val mac = ByteArray(6) { index ->
            if (index == 0) 0x02.toByte() else (Math.random() * 256).toInt().toByte()
        }
        val formatted = mac.joinToString(":") { "%02X".format(it) }
        prefs.edit().putString(PREF_HW_ADDR, formatted).apply()
        return formatted
    }

    private const val PREFS_NAME = "device_identity"
    private const val PREF_HW_ADDR = "hw_addr"
}
