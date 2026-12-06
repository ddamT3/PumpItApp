package com.example.tandemapp.data

import java.security.MessageDigest
import java.nio.charset.StandardCharsets

/** Private generation metadata only. Never log the binding or account identifier. */
internal object CacheAccountBinding {
    fun fromPumperId(id: String): String {
        require(id.isNotBlank())
        return MessageDigest.getInstance("SHA-256")
            .digest(("TandemSourceRT/cache-account/v1:" + id).toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun matches(manifest: ChartCacheManifest, id: String): Boolean =
        id.isNotBlank() && manifest.accountBinding != null &&
            manifest.accountBinding == fromPumperId(id)
}
