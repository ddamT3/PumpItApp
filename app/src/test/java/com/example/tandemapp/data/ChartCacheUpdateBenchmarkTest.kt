package com.example.tandemapp.data

import java.io.File
import java.time.LocalDate
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ChartCacheUpdateBenchmarkTest {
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
	fun benchmarkRepeatedUpdate() {
		val limit = System.getProperty("tandem.benchmark.maxHeapMiB")?.toLong()
		val directoryPath = System.getProperty("tandem.descriptor.directory")
		assumeTrue(limit != null && directoryPath != null)
		assertTrue(runtime.maxMemory() <= requireNotNull(limit) * 1048576L)
		val root = Files.createTempDirectory(File(requireNotNull(directoryPath)).canonicalFile.toPath(), "update-benchmark-").toFile()
		try {
			val sources = 17
			val events = 187484
			val padding = "x".repeat(220)
			var global = 0
			val files = (0 until sources).map { source ->
				File(root, "synthetic_$source.json").apply {
					bufferedWriter(Charsets.UTF_8).use { out ->
						out.write("{\"events\":[")
						repeat(events / sources + if (source < events % sources) 1 else 0) { i ->
							if (i != 0) out.write(",")
							val e = global++
							if (e % 20 == 0)
								out.write("""{"eventCode":399,"eventProperties":{"egvTimeStamp":${e+1},"currentGlucoseDisplayValue":100}}""")
							else
								out.write("""{"eventCode":219,"eventProperties":{"synthetic":"$padding"}}""")
						}
						out.write("],\"clockChanges\":null}")
					}
				}
			}
			assertEquals(events, global)
			println("SOURCES=$sources EVENTS=$events PAYLOAD_BYTES=${files.sumOf { it.length() }} DIRECTORY_SYNC=SIMULATED")
			val store = File(root, "store").canonicalFile
			assertTrue(File(store, "generations").mkdirs())
			val today = LocalDate.of(2008, 1, 3)
			fun poll(number: Int, previous: ChartCacheSnapshot?): ChartCacheSnapshot {
				val stage = Files.createTempDirectory(store.toPath(), ".download-").toFile()
				try {
					val archives = measure("capture_$number") {
						PumpPayloadCapture.captureBatch(stage, files.mapIndexed { i, file ->
							"synthetic_$i" to { file.inputStream() }
						})
					}
					assertEquals(events.toLong(), archives.sumOf { it.descriptor.eventCount })
					return measure("update_$number") {
						ChartCacheUpdate.updateFromPrevious(store, archives, today, previous,
							disposableDownload = stage, syncDirectory = {})
					}
				} finally {
					assertTrue(stage.deleteRecursively())
				}
			}
			val first = poll(1, null)
			assertEquals(9375, first.dataset.cgm.size)
			assertTrue(first.dataset.pumpEventsSources.isEmpty())
			val second = poll(2, first)
			assertEquals(first.dataset, second.dataset)
			assertTrue(first.directory.isDirectory)
			measure("prune_second") {
				assertEquals(1, ChartCachePrune.retainCurrentOnly(store, second, syncDirectory = {}))
			}
			assertTrue(!first.directory.exists())
			assertEquals(1, File(store, "generations").listFiles()!!.size)
			assertEquals(sources, second.manifest.payloads.size)
			assertEquals(events.toLong(), second.manifest.payloads.sumOf { it.eventCount })
			assertEquals(399, second.readOriginalEvent(0, 0)["eventCode"].toString().toInt())
			val recovered = measure("reopen") { ChartCacheRecovery.inspect(store) }
			assertTrue(recovered is ChartCacheRecovery.Result.Published)
			assertEquals(second.manifest, (recovered as ChartCacheRecovery.Result.Published).manifest)
			val third = poll(3, second)
			assertEquals(second.dataset, third.dataset)
			measure("prune") {
				assertEquals(1, ChartCachePrune.retainCurrentOnly(store, third, syncDirectory = {}))
			}
			assertTrue(!first.directory.exists())
			assertTrue(!second.directory.exists())
			assertEquals(third.manifest, (ChartCacheRecovery.inspect(store) as ChartCacheRecovery.Result.Published).manifest)
			fun retainedBytes() = File(store, "generations").walkTopDown()
				.filter { it.isFile }.sumOf { it.length() }
			val stableBytes = retainedBytes()
			// Rewrite synthetic fixtures incrementally, without loading a full response in heap.
			// Preserve event count and byte volume; change every CGM value in each assignment.
			for (file in files) {
				val replacement = File(root, "replacement.json")
				file.bufferedReader(Charsets.UTF_8).use { input ->
					replacement.bufferedWriter(Charsets.UTF_8).use { output ->
						// The source is one JSON line, so process fixed-size chunks with overlap.
						val token = "\"currentGlucoseDisplayValue\":100"
						val buffer = CharArray(8192)
						var carry = ""
						while (true) {
							val n = input.read(buffer)
							if (n < 0) break
							val chunk = carry + String(buffer, 0, n)
							val safe = maxOf(0, chunk.length - token.length + 1)
							var cursor = 0
							while (cursor < safe) {
								if (chunk.startsWith(token, cursor)) {
									output.write("\"currentGlucoseDisplayValue\":101")
									cursor += token.length
								} else {
									output.write(chunk[cursor].code)
									cursor++
								}
							}
							carry = chunk.substring(cursor)
						}
						output.write(carry.replace(token, "\"currentGlucoseDisplayValue\":101"))
					}
				}
				assertEquals(file.length(), replacement.length())
				Files.move(replacement.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
			}
			val fourth = poll(4, third)
			assertEquals(sources, fourth.manifest.payloads.size)
			assertEquals(events.toLong(), fourth.manifest.payloads.sumOf { it.eventCount })
			assertEquals(9375, fourth.dataset.cgm.size)
			assertTrue(fourth.dataset.cgm.all { it.value == 101 })
			assertTrue(third.dataset.cgm.all { it.value == 100 })
			assertEquals(files.map { ChartCacheManifestFiles.fingerprint(it, it.length()).sha256 },
				fourth.manifest.payloads.map { it.sha256 })
			measure("prune_delta") {
				assertEquals(1, ChartCachePrune.retainCurrentOnly(store, fourth, syncDirectory = {}))
			}
			assertTrue(!third.directory.exists())
			assertEquals(1, File(store, "generations").listFiles()!!.size)
			assertEquals(stableBytes, retainedBytes())
			assertEquals(fourth.manifest, (ChartCacheRecovery.inspect(store) as ChartCacheRecovery.Result.Published).manifest)
			println("DELTA_POLL=PASS RETAINED_BYTES=${retainedBytes()} GENERATIONS=1")
			println("OPTIMIZED_PATH=YES INTEGRITY=PASS")
		} finally {
			assertTrue(root.deleteRecursively())
		}
	}
}
