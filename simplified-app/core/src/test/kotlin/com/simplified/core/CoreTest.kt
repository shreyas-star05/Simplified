package com.simplified.core

import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test
    fun allChecksPass() {
        val (count, failures) = CoreChecks.run()
        println("Core checks: $count run, ${failures.size} failed")
        failures.forEach { println("FAIL: $it") }
        assertTrue("Failures:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
