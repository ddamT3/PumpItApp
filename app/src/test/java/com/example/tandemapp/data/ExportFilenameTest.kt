package com.example.tandemapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFilenameTest {
	@Test fun masksPrefixAndKeepsLastFour() {
		assertEquals("xxx5678", ExportFilename.maskIdentifier("12345678"))
		assertEquals("xxx3456", ExportFilename.maskIdentifier("abcdef123456"))
		assertEquals("xxxabcd",
			ExportFilename.maskIdentifier("00000000-0000-4000-8000-00000000abcd"))
	}

	@Test fun distinctSuffixesDistinguishPumps() {
		assertNotEquals(ExportFilename.maskIdentifier("12345678"),
			ExportFilename.maskIdentifier("87654321"))
	}

	@Test fun shortAndMissingIdentifiersDoNotExposeFullValue() {
		assertEquals("x", ExportFilename.maskIdentifier("7"))
		assertEquals("x234", ExportFilename.maskIdentifier("1234"))
		assertEquals("unknown", ExportFilename.maskIdentifier(""))
		assertEquals("unknown", ExportFilename.maskIdentifier("unknown"))
	}

	@Test fun masksUnsafeFilenameCharacters() {
		val masked = ExportFilename.maskIdentifier("1234*?/:")
		assertEquals("xxxxxxx", masked)
		assertTrue(masked.matches(Regex("[A-Za-z0-9]+")))
	}
}
