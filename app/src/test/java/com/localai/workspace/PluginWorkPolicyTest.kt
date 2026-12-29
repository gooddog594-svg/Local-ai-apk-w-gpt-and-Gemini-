package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class PluginWorkPolicyTest {
    @Test fun onlyIdleLaneAllowsNewWork() {
        for (mask in 0..31) {
            assertEquals(mask == 0, PluginWorkPolicy.idle((mask and 1) != 0, (mask and 2) != 0,
                (mask and 4) != 0, (mask and 8) != 0, (mask and 16) != 0))
        }
    }
}
