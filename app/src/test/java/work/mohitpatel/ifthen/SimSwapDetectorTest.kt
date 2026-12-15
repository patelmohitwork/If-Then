package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.engine.SimCheckOutcome
import work.mohitpatel.ifthen.engine.SimSwapDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SimSwapDetectorTest {

    @Test
    fun detectsInitialBaselineUnchangedAndSwappedSimFingerprints() {
        val salt = "deadbeefcafebabe"
        val originalSlots = listOf("sub=1:slot=0:mcc=405:mnc=857:op=Jio")

        // No SIM ready
        val unavail = SimSwapDetector.evaluateFingerprintChange("", "", emptyList(), "", salt)
        assertEquals(SimCheckOutcome.UNAVAILABLE, unavail.outcome)

        // First boot / baseline initialization
        val initEval = SimSwapDetector.evaluateFingerprintChange("", "", originalSlots, "Jio (405-857)", salt)
        assertEquals(SimCheckOutcome.INITIALIZED, initEval.outcome)

        // Reboot with exact same SIM
        val sameEval = SimSwapDetector.evaluateFingerprintChange(
            savedHash = initEval.newHash,
            savedSummary = initEval.currentSummary,
            currentSlots = originalSlots,
            currentSummary = "Jio (405-857)",
            salt = salt
        )
        assertEquals(SimCheckOutcome.UNCHANGED, sameEval.outcome)

        // Reboot or SIM reload with a different SIM
        val newSlots = listOf("sub=4:slot=0:mcc=404:mnc=45:op=Airtel")
        val swapEval = SimSwapDetector.evaluateFingerprintChange(
            savedHash = initEval.newHash,
            savedSummary = initEval.currentSummary,
            currentSlots = newSlots,
            currentSummary = "Airtel (404-45)",
            salt = salt
        )
        assertEquals(SimCheckOutcome.SWAPPED, swapEval.outcome)
        assertNotEquals(initEval.newHash, swapEval.newHash)
        assertEquals("Jio (405-857)", swapEval.previousSummary)
        assertEquals("Airtel (404-45)", swapEval.currentSummary)
    }
}
