package com.antigravity.wear.data

import android.content.Context
import android.content.SharedPreferences
import com.antigravity.wear.BuildConfig

class PreferencesManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("antigravity_wear_prefs", Context.MODE_PRIVATE)

    var serverIp: String
        get() {
            val saved = prefs.getString(KEY_IP, null)
            return if (!saved.isNullOrBlank()) saved.trim() else BuildConfig.DEFAULT_SERVER_IP
        }
        set(value) = prefs.edit().putString(KEY_IP, value.trim()).apply()

    var serverPort: Int
        get() = prefs.getInt(KEY_PORT, DEFAULT_PORT)
        set(value) = prefs.edit().putInt(KEY_PORT, value).apply()

    var serverUrl: String
        get() = prefs.getString(KEY_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_URL, value.trim()).apply()

    var authToken: String
        get() {
            val saved = prefs.getString(KEY_TOKEN, null)
            return if (!saved.isNullOrBlank()) saved.trim() else BuildConfig.DEFAULT_AUTH_TOKEN
        }
        set(value) = prefs.edit().putString(KEY_TOKEN, value.trim()).apply()

    var evolutionStage: String
        get() {
            val raw = prefs.getString(KEY_STAGE, "sentinel") ?: "sentinel"
            return if (raw == "aegis") "aegis" else "sentinel"
        }
        set(value) = prefs.edit().putString(KEY_STAGE, value).apply()

    var approvalCount: Int
        get() = prefs.getInt(KEY_APPROVALS, 0)
        set(value) = prefs.edit().putInt(KEY_APPROVALS, value).apply()

    var lastEvolvedDay: Int
        get() = prefs.getInt(KEY_LAST_EVOLVED_DAY, -1)
        set(value) = prefs.edit().putInt(KEY_LAST_EVOLVED_DAY, value).apply()

    var backgroundServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_BG_SERVICE, true)
        set(value) = prefs.edit().putBoolean(KEY_BG_SERVICE, value).apply()

    val localBaseUrl: String?
        get() {
            val ip = serverIp.trim()
            return if (ip.isNotEmpty()) "http://$ip:$serverPort".trimEnd('/') else null
        }

    val remoteBaseUrl: String?
        get() {
            val custom = serverUrl.trim()
            if (custom.isEmpty()) return null
            return if (custom.startsWith("http://") || custom.startsWith("https://")) {
                custom.trimEnd('/')
            } else {
                "https://$custom".trimEnd('/')
            }
        }

    val baseUrl: String
        get() = remoteBaseUrl ?: localBaseUrl ?: ""

    fun incrementApproval(): Int {
        val next = approvalCount + 1
        approvalCount = next
        return next
    }

    companion object {
        const val DEFAULT_PORT = 8765
        private const val KEY_IP = "server_ip"
        private const val KEY_PORT = "server_port"
        private const val KEY_URL = "server_url"
        private const val KEY_TOKEN = "auth_token"
        private const val KEY_STAGE = "evolution_stage"
        private const val KEY_APPROVALS = "approval_count"
        private const val KEY_LAST_EVOLVED_DAY = "last_evolved_day"
        private const val KEY_BG_SERVICE = "bg_service_enabled"
    }
}
