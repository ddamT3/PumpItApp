package com.example.tandemapp.data

import org.junit.Assert.*
import org.junit.Test

class CacheAccountBindingTest {
    @Test fun bindingIsDeterministicAndAccountSpecific() {
        val a = CacheAccountBinding.fromPumperId("synthetic-account-a")
        val b = CacheAccountBinding.fromPumperId("synthetic-account-b")
        assertTrue(ChartCacheManifest.isSha256(a))
        assertEquals(a, CacheAccountBinding.fromPumperId("synthetic-account-a"))
        assertNotEquals(a, b)
        val manifest = ChartCacheManifest(1, ChartCacheManifest.newGenerationId(),
            ChartCacheManifest.DatasetArchive(1, "0".repeat(64)), emptyList())
        assertFalse(CacheAccountBinding.matches(manifest, "synthetic-account-a"))
        val bound = manifest.copy(accountBinding = a)
        assertTrue(CacheAccountBinding.matches(bound, "synthetic-account-a"))
        assertFalse(CacheAccountBinding.matches(bound, "synthetic-account-b"))
        assertFalse(CacheAccountBinding.matches(bound, ""))
        val encoded = kotlinx.serialization.json.Json.encodeToString(ChartCacheManifest.serializer(), bound)
        assertEquals(bound, kotlinx.serialization.json.Json.decodeFromString(ChartCacheManifest.serializer(), encoded))
    }
    @Test fun sensorSetCacheIsBoundAndLegacyRecordIsRejected() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val data = com.example.tandemapp.model.SensorSetData(
            dataTimestamp = "2026-12-05T12:00:00Z", remainingInsulinUnits = 20)
        val record = SensorSetCacheRecord(CacheAccountBinding.fromPumperId("synthetic-account-a"), data)
        val encoded = json.encodeToString(SensorSetCacheRecord.serializer(), record)
        val decoded = json.decodeFromString(SensorSetCacheRecord.serializer(), encoded)
        assertEquals(record, decoded)
        assertTrue(decoded.matchesAccount("synthetic-account-a"))
        assertFalse(decoded.matchesAccount("synthetic-account-b"))
        assertFalse(decoded.matchesAccount(""))
        val legacy = json.encodeToString(com.example.tandemapp.model.SensorSetData.serializer(), data)
        assertTrue(runCatching { json.decodeFromString(SensorSetCacheRecord.serializer(), legacy) }.isFailure)
    }
}
