package com.nzm.wallet.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BusyRunnerTest {
    @Test
    fun secondJobIsIgnoredWhileBusy() {
        val runner = BusyRunner(CoroutineScope(Dispatchers.Unconfined))
        val network = CompletableDeferred<Unit>()
        val ran = mutableListOf<String>()

        runner.launch { network.await(); ran += "review" }
        runner.launch { ran += "load abi" }
        assertTrue(runner.busy)

        network.complete(Unit)
        assertFalse(runner.busy)
        assertEquals(listOf("review"), ran)

        runner.launch { ran += "load abi" }
        assertEquals(listOf("review", "load abi"), ran)
    }
}
