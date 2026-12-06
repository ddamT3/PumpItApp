package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PumpPayloadCaptureTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })

	@Test(timeout = 30000L)
	fun preservesOriginalBytesAndDescriptor() {
		val root = temp.newFolder()
		val raw = """{"events":[{"eventCode":13,"unknown":true}],"clockChanges":null}"""
		val archive = PumpPayloadCapture.capture(raw.byteInputStream(), root, "payload_0.json", "synthetic")
		assertEquals(raw, File(root, "payload_0.json").readText())
		assertEquals(1L, archive.descriptor.eventCount)
		assertEquals("synthetic", archive.descriptor.requestedAssignmentId)
		assertEquals(kotlinx.serialization.json.JsonNull, archive.descriptor.clockChanges)
	}

	@Test(timeout = 30000L)
	fun rejectsInvalidPayloadAndCleansStage() {
		val root = temp.newFolder()
		try {
			PumpPayloadCapture.capture("{}".byteInputStream(), root, "payload_0.json", null)
			fail("Expected rejection")
		} catch (_: IOException) {
			assertTrue(root.list()!!.isEmpty())
		}
	}

	@Test(timeout = 30000L)
	fun existingArchiveIsNotOverwritten() {
		val root = temp.newFolder()
		val existing = File(root, "payload_0.json").apply { writeText("keep") }
		try {
			PumpPayloadCapture.capture("{}".byteInputStream(), root, existing.name, null)
			fail("Expected rejection")
		} catch (_: IOException) {
			assertEquals("keep", existing.readText())
		}
	}

	@Test(timeout = 30000L)
	fun batchPreservesAssignmentOrderAndOriginalArchives() {
		val root = temp.newFolder()
		val one = """{"events":[{"eventCode":399}],"clockChanges":null}"""
		val two = """{"events":[{"eventCode":81}],"clockChanges":null}"""
		val archives = PumpPayloadCapture.captureBatch(root, listOf(
			"assignment-a" to { one.byteInputStream() },
			"assignment-b" to { two.byteInputStream() }))
		assertEquals(listOf("assignment-a", "assignment-b"),
			archives.map { it.descriptor.requestedAssignmentId })
		assertEquals(listOf("payload_0.json", "payload_1.json"),
			archives.map { it.descriptor.archiveReference })
		assertEquals(one, File(root, "payload_0.json").readText())
		assertEquals(two, File(root, "payload_1.json").readText())
	}

	@Test(timeout = 30000L)
	fun batchRejectsAggregateBytesWithoutOpeningSecondInput() {
		val root = temp.newFolder()
		val raw = """{"events":[{"eventCode":219}]}"""
		var secondOpened = false
		val limits = LegacyCacheExtractor.Limits(maxOutputBytes = raw.toByteArray().size.toLong())
		try {
			PumpPayloadCapture.captureBatch(root, listOf(
				"a" to { raw.byteInputStream() },
				"b" to { secondOpened = true; raw.byteInputStream() }), limits)
			fail("Expected aggregate limit rejection")
		} catch (_: IOException) {
			assertFalse(secondOpened)
			assertTrue(root.list()!!.isEmpty())
		}
	}

	@Test(timeout = 30000L)
	fun batchRejectsSourceCountAndPreservesExistingStage() {
		val root = temp.newFolder()
		val existing = File(root, "keep.txt").apply { writeText("keep") }
		try {
			PumpPayloadCapture.captureBatch(root, listOf(null to { "{}".byteInputStream() }))
			fail("Expected nonempty stage rejection")
		} catch (_: IOException) {
			assertEquals("keep", existing.readText())
		}
		val clean = temp.newFolder()
		val limits = LegacyCacheExtractor.Limits(maxSources = 1)
		try {
			PumpPayloadCapture.captureBatch(clean, listOf(
				"a" to { "{}".byteInputStream() },
				"b" to { "{}".byteInputStream() }), limits)
			fail("Expected source count rejection")
		} catch (_: IOException) {
			assertTrue(clean.list()!!.isEmpty())
		}
	}

	@Test(timeout = 30000L)
	fun callbackBatchRejectsMismatchedAssignmentAndCleansFiles() {
		val root = temp.newFolder()
		val raw = """{"events":[{"eventCode":219}]}"""
		try {
			PumpPayloadCapture.captureBatchUsing(root, listOf("expected")) {
				_, _, reference, bounded ->
				PumpPayloadCapture.capture(raw.byteInputStream(), root, reference, "different", bounded)
			}
			fail("Expected descriptor mismatch rejection")
		} catch (_: IOException) {
			assertTrue(root.list()!!.isEmpty())
		}
	}
	@Test(timeout = 30000L)
	fun batchRejectsAggregateAssignmentMetadataAndCleansStage() {
		val root = temp.newFolder()
		val raw = """{"events":[{"eventCode":219}]}"""
		val limits = LegacyCacheExtractor.Limits(maxRetainedMetadataBytes = 2L)
		try {
			PumpPayloadCapture.captureBatch(root, listOf("long-assignment" to { raw.byteInputStream() }), limits)
			fail("Expected metadata budget rejection")
		} catch (_: IOException) {
			assertTrue(root.list()!!.isEmpty())
		}
	}

	@Test(timeout = 30000L)
	fun callbackFailureAfterCaptureCleansPartialBatch() {
		val root = temp.newFolder()
		val raw = """{"events":[{"eventCode":219}]}"""
		try {
			PumpPayloadCapture.captureBatchUsing(root, listOf("first", "second")) {
				index, assignment, reference, bounded ->
				val archive = PumpPayloadCapture.capture(raw.byteInputStream(), root, reference, assignment, bounded)
				if (index == 1) throw IOException("Synthetic failure after capture")
				archive
			}
			fail("Expected callback failure")
		} catch (_: IOException) {
			assertTrue(root.list()!!.isEmpty())
		}
	}

}
