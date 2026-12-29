package com.localai.workspace

import java.io.File
import java.io.Reader

internal data class ModelMappingStats(val mappings: Int, val mappedKiB: Long, val residentKiB: Long, val proportionalKiB: Long)

/** Read-only, best-effort Linux file mapping observation, never a memory fit claim. */
internal object ModelMappingMonitor {
    private val header = Regex("^[0-9a-fA-F]+-[0-9a-fA-F]+\\s+[-rwxps]{4}\\s+[0-9a-fA-F]+\\s+[0-9a-fA-F]+:[0-9a-fA-F]+\\s+\\d+\\s*(.*)$")
    private val metric = Regex("^(Size|Rss|Pss):\\s+(\\d+)\\s+kB\\s*$")
    private const val MAX_CHARS = 8 * 1024 * 1024

    fun parse(reader: Reader, exactPath: String): ModelMappingStats? {
        require(exactPath.startsWith("/") && '\n' !in exactPath)
        var matched = false
        var mappings = 0
        var chars = 0L
        var mapped = 0L
        var resident = 0L
        var pss = 0L
        reader.buffered().useLines { lines ->
            for (line in lines) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Mapping sample cancelled")
                chars += line.length + 1L
                if (chars > MAX_CHARS) return null
                val mapping = header.matchEntire(line)
                if (mapping != null) {
                    matched = mapping.groupValues[1] == exactPath
                    if (matched) mappings++
                    continue
                }
                if (!matched) continue
                val value = metric.matchEntire(line) ?: continue
                val kib = value.groupValues[2].toLongOrNull() ?: return null
                when (value.groupValues[1]) {
                    "Size" -> mapped = Math.addExact(mapped, kib)
                    "Rss" -> resident = Math.addExact(resident, kib)
                    "Pss" -> pss = Math.addExact(pss, kib)
                }
            }
        }
        if (mappings == 0 || mapped <= 0 || resident > mapped || pss > resident) return null
        return ModelMappingStats(mappings, mapped, resident, pss)
    }

    fun sample(path: String): ModelMappingStats? = try {
        val canonical = File(path).canonicalPath
        File("/proc/self/smaps").bufferedReader().use { parse(it, canonical) }
    } catch (e: InterruptedException) { throw e }
      catch (_: Exception) { null }
}
