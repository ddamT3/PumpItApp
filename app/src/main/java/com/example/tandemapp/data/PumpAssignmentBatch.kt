package com.example.tandemapp.data

import java.io.IOException
import kotlinx.serialization.json.*

/** Reject an observably incomplete assignment list instead of silently publishing a subset.
 * Assignment IDs are opaque strings; exact repeated IDs require only one request.
 * No server completeness beyond the returned list is inferred.
 */
internal object PumpAssignmentBatch {
    fun parse(body: String, maxSources: Int): List<String> {
        require(maxSources in 1..128)
        val root = Json.parseToJsonElement(body) as? JsonObject
            ?: throw IOException("Invalid assignments response")
        val devices = root["devices"] as? JsonArray
            ?: throw IOException("Missing assignments list")
        if (devices.isEmpty()) throw IOException("No pump assignments")
        val ids = LinkedHashSet<String>()
        for (item in devices) {
            val device = item as? JsonObject ?: throw IOException("Invalid assignment entry")
            val id = device["assignmentId"] as? JsonPrimitive
                ?: throw IOException("Missing assignment identity")
            if (!id.isString || id.content.isBlank() || id.content != id.content.trim() ||
                id.content.any { it.isISOControl() || it in "/?#%" })
                throw IOException("Invalid assignment identity")
            ids.add(id.content)
            if (ids.size > maxSources) throw IOException("Assignment source count limit exceeded")
        }
        return ids.toList()
    }
}
