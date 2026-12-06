package com.example.tandemapp.data

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PumpArchivedDatasetBenchmarkTest {
	private val runtime = Runtime.getRuntime()
	private fun used() = runtime.totalMemory() - runtime.freeMemory()

	private fun <T> measure(phase: String, block: () -> T): T {
		val before = used()
		val peak = AtomicLong(before)
		val running = AtomicBoolean(true)
		fun sample() {
			val value = used()
			while (true) {
				val previous = peak.get()
				if (value <= previous || peak.compareAndSet(previous, value)) return
			}
		}
		val sampler = Thread {
			while (running.get()) {
				sample()
				try { Thread.sleep(2) } catch (_: InterruptedException) { break }
			}
		}
		sampler.isDaemon = true
		sampler.start()
		val start = System.nanoTime()
		val result = try { block() } finally {
			running.set(false)
			sampler.interrupt()
			sampler.join(5000)
		}
		val elapsed = (System.nanoTime() - start) / 1000000.0
		val after = used()
		sample()
		assertTrue(!sampler.isAlive)
		println("PHASE=$phase HEAP_MAX_BYTES=${runtime.maxMemory()}" +
			" HEAP_BEFORE_BYTES=$before HEAP_PEAK_OBSERVED_BYTES=${peak.get()}" +
			" HEAP_AFTER_BYTES=$after ELAPSED_MS=$elapsed")
		return result
	}


	@Test(timeout = 300000L)
	fun benchmarkConfiguredArchive() {
		val limit = System.getProperty("tandem.benchmark.maxHeapMiB")?.toLong()
		val directoryPath = System.getProperty("tandem.descriptor.directory")
		assumeTrue(limit != null && directoryPath != null)
		assertTrue(runtime.maxMemory() <= requireNotNull(limit) * 1048576L)
		val directory = File(requireNotNull(directoryPath)).canonicalFile
		require(directory.isDirectory)
		val stage = java.nio.file.Files.createTempDirectory(directory.toPath(), "archived-benchmark-").toFile()
		try {
			val file = File(stage, "synthetic.json")
			file.bufferedWriter().use { out ->
				out.write("{\"events\":[")
				repeat(187484) { i ->
					if (i != 0) out.write(",")
					if (i % 20 == 0)
						out.write("""{"eventCode":399,"eventProperties":{"egvTimeStamp":${i+1},"currentGlucoseDisplayValue":100}}""")
					else
						out.write("""{"eventCode":219,"eventProperties":{"synthetic":"${"x".repeat(220)}"}}""")
				}
				out.write("],\"clockChanges\":null}")
			}
			println("EVENTS=187484 PAYLOAD_BYTES=${file.length()} REQUESTED_HEAP_MIB=$limit")
			val archive = measure("capture") {
				file.inputStream().use { PumpPayloadCapture.capture(it, stage, "payload_0.json", "synthetic") }
			}
			val dataset = measure("extract") { PumpArchivedDataset.decode(archive) }
			assertEquals(9375, dataset.cgm.size)
			assertEquals(187480, dataset.cgm.last().source!!.eventIndex)
			assertTrue(dataset.pumpEventsSources.isEmpty())
			println("INTEGRITY=PASS")
		} finally {
			assertTrue(stage.deleteRecursively())
		}
	}
}
