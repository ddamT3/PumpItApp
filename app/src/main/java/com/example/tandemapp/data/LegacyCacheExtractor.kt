package com.example.tandemapp.data

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction

/** Resource limits and streaming validation for the current chart cache dataset. */
internal object LegacyCacheExtractor {
	data class Limits(
		val maxInputBytes: Long = 512L * 1024 * 1024,
		val maxPayloadBytes: Long = 256L * 1024 * 1024,
		val maxSources: Int = 128,
		val maxTokenChars: Int = 1024 * 1024,
		val maxDatasetBytes: Long = 32L * 1024 * 1024,
		val maxOutputBytes: Long = 512L * 1024 * 1024,
		val reserveDiskBytes: Long = 16L * 1024 * 1024,
		val maxRetainedMetadataBytes: Long = 4L * 1024 * 1024,
		val maxDatasetNodes: Int = 500000,
		val maxCgmPoints: Int = 100000
	) {
		init {
			require(maxInputBytes > 0 && maxPayloadBytes > 0)
			require(maxDatasetBytes > 0 && maxOutputBytes > 0 && reserveDiskBytes >= 0)
			require(maxRetainedMetadataBytes > 0)
			require(maxDatasetNodes > 0 && maxCgmPoints in 1..100000)
			require(maxSources in 1..128 && maxTokenChars in 1..1024 * 1024)
		}
	}

	/** Validate a separated envelope without materializing a JSON tree. */
	fun validateDataset(file: File, limits: Limits = Limits()) {
		if (!file.isFile || file.length() !in 1..limits.maxDatasetBytes)
			throw IOException("Dataset size limit exceeded")
		val budget = NodeBudget(limits.maxDatasetNodes)
		val decoder = Charsets.UTF_8.newDecoder()
			.onMalformedInput(CodingErrorAction.REPORT)
			.onUnmappableCharacter(CodingErrorAction.REPORT)
		JsonReader(PumpPayloadStreamParser.BoundedJsonReader(
			InputStreamReader(file.inputStream(), decoder), limits.maxTokenChars)).use { reader ->
			reader.isLenient = false
			fun visit(depth: Int) {
				budget.consume()
				if (depth > 64) throw IOException("Dataset depth limit exceeded")
				when (reader.peek()) {
					JsonToken.BEGIN_OBJECT -> objectMembers(reader) { visit(depth + 1) }
					JsonToken.BEGIN_ARRAY -> {
						reader.beginArray()
						while (reader.hasNext()) visit(depth + 1)
						reader.endArray()
					}
					JsonToken.STRING, JsonToken.NUMBER -> reader.nextString()
					JsonToken.BOOLEAN -> reader.nextBoolean()
					JsonToken.NULL -> reader.nextNull()
					else -> throw IOException("Unexpected dataset token")
				}
			}
			budget.consume()
			var datasetSeen = false
			var timestampSeen = false
			objectMembers(reader) { name ->
				when (name) {
					"latestTimestamp" -> {
						if (reader.peek() != JsonToken.STRING) throw IOException("Invalid timestamp")
						timestampSeen = true
						visit(1)
					}
					"dataset" -> {
						datasetSeen = true
						budget.consume()
						objectMembers(reader) { member ->
							when (member) {
								"pumpEventsSources" -> {
									reader.beginArray()
									if (reader.hasNext()) throw IOException("Unexpected embedded payloads")
									reader.endArray()
								}
								"cgm" -> {
									budget.consume()
									reader.beginArray()
									var count = 0
									while (reader.hasNext()) {
										if (++count > limits.maxCgmPoints) throw IOException("CGM point limit exceeded")
										if (reader.peek() != JsonToken.BEGIN_OBJECT) throw IOException("Invalid CGM point")
										visit(2)
									}
									reader.endArray()
								}
								else -> visit(1)
							}
						}
					}
					else -> visit(1)
				}
			}
			if (!datasetSeen || !timestampSeen || reader.peek() != JsonToken.END_DOCUMENT)
				throw IOException("Invalid dataset envelope")
		}
	}

	private fun objectMembers(reader: JsonReader, block: (String) -> Unit) {
		val names = HashSet<String>()
		var chars = 0L
		reader.beginObject()
		while (reader.hasNext()) {
			val name = reader.nextName()
			chars += name.length
			if (chars > 65536 || names.size >= 256 || !names.add(name))
				throw IOException("Invalid object member budget")
			block(name)
		}
		reader.endObject()
	}

	private class NodeBudget(private var remaining: Int) {
		fun consume() {
			if (remaining == 0) throw IOException("Dataset node limit exceeded")
			remaining--
		}
	}


}
