package com.example.data.remote

import android.util.Log
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/**
 * Structured error logger for remote/sync operations.
 * Never logs passwords, PIN hashes, or secret credentials.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it !is CancellationException } ?: exception

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
    }

    val jsonString = errorInfoJson.toString()
    runCatching { Log.e("RemoteSyncError", "Sync Error: $jsonString") }
    return jsonString
}

fun friendlyFirestoreMessage(exception: Throwable): String {
    val raw = exception.message.orEmpty()
    return when {
        raw.contains("PERMISSION_DENIED", ignoreCase = true) ->
            "Access denied by the server. Verify your license key and server configuration."
        raw.contains("Quota exceeded", ignoreCase = true) || raw.contains("429", ignoreCase = true) ->
            "Verification server rate limit reached. Local operations continue safely; please try again shortly."
        raw.contains("UNAVAILABLE", ignoreCase = true) || raw.contains("network", ignoreCase = true) ->
            "Server unreachable. Your changes remain safely saved locally."
        raw.contains("User must be signed in", ignoreCase = true) ->
            "Please sign in with Google in Backup Settings or activate your license key."
        else -> raw.ifBlank { "Remote operation failed. Local changes remain safely saved." }
    }
}
