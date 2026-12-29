package com.localai.workspace

import java.io.StringReader
import org.junit.Assert.*
import org.junit.Test

class ModelMappingMonitorTest {
    @Test fun sumsOnlyExactFileMappings() {
        val input = """1000-2000 r--p 00000000 00:01 1 /data/model.gguf
Size: 1024 kB
Rss: 500 kB
Pss: 400 kB
2000-3000 r--p 00001000 00:01 2 /data/model.gguf.other
Size: 9999 kB
Rss: 9999 kB
Pss: 9999 kB
3000-4000 r--p 00002000 00:01 1 /data/model.gguf
Size: 2048 kB
Rss: 200 kB
Pss: 100 kB
4000-5000 rw-p 00000000 00:00 0
Size: 100 kB
Rss: 100 kB
Pss: 100 kB
"""
        assertEquals(ModelMappingStats(2, 3072, 700, 500), ModelMappingMonitor.parse(StringReader(input), "/data/model.gguf"))
        assertNull(ModelMappingMonitor.parse(StringReader(input), "/data/missing.gguf"))
    }
    @Test fun rejectsInconsistentOrIncompleteSample() {
        val bad = """1000-2000 r--p 00000000 00:01 1 /m.gguf
Size: 1 kB
Rss: 2 kB
Pss: 2 kB
"""
        assertNull(ModelMappingMonitor.parse(StringReader(bad), "/m.gguf"))
    }
}
