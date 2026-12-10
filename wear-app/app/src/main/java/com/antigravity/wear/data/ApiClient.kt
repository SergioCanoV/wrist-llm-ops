package com.antigravity.wear.data

import android.util.Log
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class ApiClient(private val prefs: PreferencesManager) {

    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private var lastDiscoveryAttemptMs: Long = 0L

    // Timeout de 3.5s para permitir fallback veloz entre Cloudflare y Wi-Fi Local
    private val client = OkHttpClient.Builder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(6000, TimeUnit.MILLISECONDS)
        .writeTimeout(6000, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun addAuthHeader(builder: Request.Builder): Request.Builder {
        val token = prefs.authToken
        if (token.isNotEmpty()) {
            builder.header("X-Watch-Token", token)
        }
        return builder
    }

    private fun pickPreferredLanIp(localIps: List<LocalIp>?): String? {
        if (localIps.isNullOrEmpty()) return null
        val valid = localIps.map { it.address.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("169.254.") && !it.startsWith("127.") }
        return valid.firstOrNull {
            it.startsWith("192.168.") || it.startsWith("10.") || it.startsWith("172.")
        } ?: valid.firstOrNull()
    }

    private fun syncServerMetadata(tunnelUrl: String?, localIps: List<LocalIp>?) {
        if (!tunnelUrl.isNullOrBlank() && tunnelUrl.startsWith("https://")) {
            val trimmed = tunnelUrl.trim()
            if (trimmed != prefs.serverUrl.trim()) {
                Log.d("ApiClient", "Auto-sincronizando URL de Cloudflare Tunnel: $trimmed")
                prefs.serverUrl = trimmed
            }
        }
        val lanIp = pickPreferredLanIp(localIps)
        if (!lanIp.isNullOrBlank() && lanIp != prefs.serverIp.trim()) {
            Log.d("ApiClient", "Auto-sincronizando IP LAN de PC: $lanIp")
            prefs.serverIp = lanIp
        }
    }

    private fun discoverLanServerViaUdp(): String? {
        val now = System.currentTimeMillis()
        if (now - lastDiscoveryAttemptMs < 3000L) {
            return null
        }
        lastDiscoveryAttemptMs = now

        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            socket.broadcast = true
            socket.soTimeout = 1200

            val probe = "ANTIGRAVITY_DISCOVER".toByteArray(Charsets.UTF_8)
            val broadcastAddr = InetAddress.getByName("255.255.255.255")
            val packet = DatagramPacket(probe, probe.size, broadcastAddr, prefs.serverPort + 1)
            socket.send(packet)

            val buffer = ByteArray(1024)
            val responsePacket = DatagramPacket(buffer, buffer.size)
            socket.receive(responsePacket)

            val json = String(responsePacket.data, 0, responsePacket.length, Charsets.UTF_8)
            val discovery = gson.fromJson(json, DiscoveryResponse::class.java)
            val discoveredIp = pickPreferredLanIp(discovery.localIps)
                ?: responsePacket.address.hostAddress

            if (!discoveredIp.isNullOrBlank()) {
                prefs.serverIp = discoveredIp
                if (discovery.port in 1..65535) {
                    prefs.serverPort = discovery.port
                }
                if (!discovery.tunnelUrl.isNullOrBlank() && discovery.tunnelUrl.startsWith("https://")) {
                    prefs.serverUrl = discovery.tunnelUrl.trim()
                }
                val discoveredBase = "http://$discoveredIp:${prefs.serverPort}"
                Log.i("ApiClient", "Servidor PC autodescubierto por UDP LAN: $discoveredBase")
                discoveredBase
            } else {
                null
            }
        } catch (e: Exception) {
            Log.d("ApiClient", "Autodescubrimiento UDP sin respuesta: ${e.message}")
            null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {}
        }
    }

    private fun getCandidateBaseUrls(): List<String> {
        val candidates = mutableListOf<String>()
        prefs.remoteBaseUrl?.let { candidates.add(it) }
        prefs.localBaseUrl?.let { local ->
            if (!candidates.contains(local)) {
                candidates.add(local)
            }
        }
        return candidates
    }

    private inline fun <T> executeSingleCandidate(
        base: String,
        endpoint: String,
        isPost: Boolean,
        body: RequestBody?,
        crossinline parser: (String) -> T,
        crossinline extractTunnelUrl: (T) -> String?,
        crossinline extractLocalIps: (T) -> List<LocalIp>?
    ): T? {
        val fullUrl = "$base$endpoint"
        val reqBuilder = Request.Builder().url(fullUrl)
        if (isPost && body != null) {
            reqBuilder.post(body)
        } else {
            reqBuilder.get()
        }
        val request = addAuthHeader(reqBuilder).build()

        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                val bodyStr = response.body?.string() ?: ""
                val parsed = parser(bodyStr)
                syncServerMetadata(extractTunnelUrl(parsed), extractLocalIps(parsed))
                return parsed
            }
            throw Exception("HTTP ${response.code} en $base")
        }
    }

    private inline fun <T> executeWithDualFallback(
        endpoint: String,
        isPost: Boolean,
        body: RequestBody?,
        crossinline parser: (String) -> T,
        crossinline extractTunnelUrl: (T) -> String?,
        crossinline extractLocalIps: (T) -> List<LocalIp>?
    ): Result<T> {
        val candidates = getCandidateBaseUrls().toMutableList()
        var lastException: Exception? = null

        for (base in candidates) {
            try {
                val parsed = executeSingleCandidate(
                    base, endpoint, isPost, body, parser, extractTunnelUrl, extractLocalIps
                )
                if (parsed != null) return Result.success(parsed)
            } catch (e: Exception) {
                lastException = e
                Log.w("ApiClient", "Fallo al conectar con $base$endpoint: ${e.message}")
            }
        }

        // Si ambos fallaron (p.ej. túnel expirado + IP DHCP de PC cambió), descubrir PC en la LAN por UDP
        val discoveredBase = discoverLanServerViaUdp()
        if (discoveredBase != null && !candidates.contains(discoveredBase)) {
            try {
                val parsed = executeSingleCandidate(
                    discoveredBase, endpoint, isPost, body, parser, extractTunnelUrl, extractLocalIps
                )
                if (parsed != null) return Result.success(parsed)
            } catch (e: Exception) {
                lastException = e
                Log.w("ApiClient", "Fallo con IP descubierta $discoveredBase$endpoint: ${e.message}")
            }
        }

        return Result.failure(lastException ?: Exception("No se pudo conectar a ningún servidor"))
    }

    suspend fun getPendingRequests(): Result<List<PendingRequest>> = withContext(Dispatchers.IO) {
        val res = executeWithDualFallback(
            endpoint = "/api/pending",
            isPost = false,
            body = null,
            parser = { json -> gson.fromJson(json, PendingResponse::class.java) },
            extractTunnelUrl = { it.tunnelUrl },
            extractLocalIps = { it.localIps }
        )
        res.map { it.pending }
    }

    suspend fun sendResponse(
        id: String,
        decision: String,
        reason: String?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val payload = RespondPayload(id, decision, reason)
        val jsonBody = gson.toJson(payload).toRequestBody(jsonMediaType)
        val res = executeWithDualFallback(
            endpoint = "/api/respond",
            isPost = true,
            body = jsonBody,
            parser = { json -> gson.fromJson(json, RespondResponse::class.java) },
            extractTunnelUrl = { it.tunnelUrl },
            extractLocalIps = { it.localIps }
        )
        res.map { it.success }
    }

    suspend fun checkStatus(): Result<StatusResponse> = withContext(Dispatchers.IO) {
        executeWithDualFallback(
            endpoint = "/api/status",
            isPost = false,
            body = null,
            parser = { json -> gson.fromJson(json, StatusResponse::class.java) },
            extractTunnelUrl = { it.tunnelUrl },
            extractLocalIps = { it.localIps }
        )
    }
}
