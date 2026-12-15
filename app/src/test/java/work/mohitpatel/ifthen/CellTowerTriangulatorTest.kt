package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.engine.CellTowerTriangulator
import work.mohitpatel.ifthen.engine.ObservedCellTower
import work.mohitpatel.ifthen.engine.RawCellObservation
import work.mohitpatel.ifthen.engine.ResolvedTower
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellTowerTriangulatorTest {

    @Test
    fun threeTowerCentroidBiasesTowardStrongestSignal() {
        val t1 = ResolvedTower(
            ObservedCellTower("lte", 404, 45, 100, 1001, dbm = -60), // strongest
            lat = 28.6000,
            lng = 77.2000
        )
        val t2 = ResolvedTower(
            ObservedCellTower("lte", 404, 45, 100, 1002, dbm = -90),
            lat = 28.6200,
            lng = 77.2000
        )
        val t3 = ResolvedTower(
            ObservedCellTower("lte", 404, 45, 100, 1003, dbm = -95),
            lat = 28.6000,
            lng = 77.2200
        )

        val result = CellTowerTriangulator.computeWeightedCentroid(listOf(t1, t2, t3))
        assertNotNull(result)
        assertEquals(3, result!!.towerCount)
        assertEquals("3-Tower Triangulation", result.source)
        // Because t1 (-60 dBm) is vastly stronger than t2 (-90 dBm) and t3 (-95 dBm),
        // the weighted center point must lie much closer to t1 than the unweighted mean (28.6066, 77.2066).
        assertTrue(result.lat < 28.6020)
        assertTrue(result.lng < 77.2020)
        assertTrue(result.accuracyM >= 250f)
    }

    @Test
    fun neighborCellsInheritServingMccAndMncWhenNull() {
        val raw = listOf(
            RawCellObservation("lte", mcc = 405, mnc = 857, area = 324, cid = 1001L, pci = 11, dbm = -82, isRegistered = true),
            RawCellObservation("lte", mcc = null, mnc = null, area = 324, cid = 1002L, pci = 22, dbm = -90, isRegistered = false),
            RawCellObservation("nr", mcc = 0, mnc = null, area = 324, cid = 1003L, pci = 33, dbm = -95, isRegistered = false),
            RawCellObservation("lte", mcc = null, mnc = null, area = 324, cid = 0L, pci = 44, dbm = -88, isRegistered = false)
        )
        val normalized = CellTowerTriangulator.normalizeRawTowers(raw)
        assertEquals(3, normalized.size)
        assertEquals(405, normalized[0].mcc)
        assertEquals(857, normalized[0].mnc)
        assertEquals(405, normalized[1].mcc)
        assertEquals(857, normalized[1].mnc)
        assertEquals(1002L, normalized[1].cid)
        assertEquals(405, normalized[2].mcc)
        assertEquals(857, normalized[2].mnc)
        assertEquals("nr", normalized[2].radio)
    }
}
