package com.antigravity.wear.data

import com.google.gson.annotations.SerializedName

data class PendingResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("count") val count: Int,
    @SerializedName("tunnelUrl") val tunnelUrl: String? = null,
    @SerializedName("localIps") val localIps: List<LocalIp>? = null,
    @SerializedName("pending") val pending: List<PendingRequest> = emptyList()
)

data class PendingRequest(
    @SerializedName("id") val id: String,
    @SerializedName("timestamp") val timestamp: Long,
    @SerializedName("toolCall") val toolCall: ToolCall?,
    @SerializedName("lastUserInput") val lastUserInput: String?,
    @SerializedName("conversationId") val conversationId: String?,
    @SerializedName("workspacePaths") val workspacePaths: List<String>?,
    @SerializedName("stepIdx") val stepIdx: Int?
) {
    val toolName: String
        get() = toolCall?.name?.uppercase() ?: "COMANDO"

    val commandSummary: String
        get() {
            val summary = toolCall?.args?.get("toolSummary") as? String
            return summary ?: lastUserInput ?: "Solicitud de Antigravity"
        }

    val commandDetail: String
        get() {
            val cmd = toolCall?.args?.get("CommandLine") as? String
            if (!cmd.isNullOrBlank()) return cmd

            val path = toolCall?.args?.get("Path") as? String
            if (!path.isNullOrBlank()) return path

            val content = toolCall?.args?.get("Content") as? String
            if (!content.isNullOrBlank()) return content.take(120)

            return toolCall?.args?.toString() ?: "Sin argumentos"
        }
}

data class ToolCall(
    @SerializedName("name") val name: String?,
    @SerializedName("args") val args: Map<String, Any?>?
)

data class RespondPayload(
    @SerializedName("id") val id: String,
    @SerializedName("decision") val decision: String,
    @SerializedName("reason") val reason: String?
)

data class RespondResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("id") val id: String?,
    @SerializedName("decision") val decision: String?,
    @SerializedName("tunnelUrl") val tunnelUrl: String? = null,
    @SerializedName("localIps") val localIps: List<LocalIp>? = null
)

data class StatusResponse(
    @SerializedName("status") val status: String,
    @SerializedName("port") val port: Int,
    @SerializedName("uptime") val uptime: Long,
    @SerializedName("pendingCount") val pendingCount: Int,
    @SerializedName("tunnelUrl") val tunnelUrl: String? = null,
    @SerializedName("localIps") val localIps: List<LocalIp>?
)

data class DiscoveryResponse(
    @SerializedName("port") val port: Int,
    @SerializedName("localIps") val localIps: List<LocalIp>?,
    @SerializedName("tunnelUrl") val tunnelUrl: String? = null
)

data class LocalIp(
    @SerializedName("interface") val iface: String,
    @SerializedName("address") val address: String
)
