package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.engine.DeviceRuntimeInfoProvider
import work.mohitpatel.ifthen.engine.ExecutionContext
import work.mohitpatel.ifthen.engine.LocationSnapshot
import work.mohitpatel.ifthen.engine.VariableResolver
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VariableResolverTest {

    @Test
    fun resolvesSenderCapturesAndLazyLocationOnlyWhenNeeded() = runTest {
        var locationCalled = false
        val provider = object : DeviceRuntimeInfoProvider {
            override fun getBatteryPercent(): Int = 82
            override fun getNetworkSummary(): String = "Wi-Fi"
            override fun resolveContactName(phoneNumber: String): String = "Alice"
            override suspend fun fetchLocationOnDemand(timeoutSec: Int, useCellFallback: Boolean): LocationSnapshot {
                locationCalled = true
                return LocationSnapshot(
                    lat = 37.422,
                    lng = -122.084,
                    accuracyM = 12f,
                    source = "GPS",
                    cellTowers = "LTE 310-410 LAC:1 CID:2 (-80dBm)",
                    towerCount = 3
                )
            }
        }
        val resolver = VariableResolver(provider)
        val ctx = ExecutionContext(
            triggerVars = mutableMapOf("sender" to "+15551234567", "message" to "FIND key"),
            captures = listOf("key")
        )

        val noLocOut = resolver.resolve("Hi {sender_name} ({sender}) cmd={capture_1} bat={battery}%", ctx)
        assertFalse(locationCalled)
        assertEquals("Hi Alice (+15551234567) cmd=key bat=82%", noLocOut)

        val withLocOut = resolver.resolve("Go {maps_link} via {location_source} ({tower_count})", ctx)
        assertTrue(locationCalled)
        assertEquals("Go https://maps.google.com/?q=37.422000,-122.084000 via GPS (3)", withLocOut)
    }

    @Test
    fun resolvesDiagnosticsWildcardsAndPersistentVariables() = runTest {
        val provider = object : DeviceRuntimeInfoProvider {
            override fun getBatteryPercent(): Int = 64
            override fun getNetworkSummary(): String = "Wi-Fi"
            override fun resolveContactName(phoneNumber: String): String = phoneNumber
            override suspend fun fetchLocationOnDemand(timeoutSec: Int, useCellFallback: Boolean): LocationSnapshot? = null
            override fun getWifiSsid(): String = "OfficeWifi"
            override fun getChargingStatus(): String = "Charging (USB)"
            override fun getStorageFreeSummary(): String = "48.2 GB free"
            override fun getUptimeSummary(): String = "1d 3h 10m"
            override fun getDeviceModel(): String = "OPPO CPH2487"
            override fun getRuleVariable(key: String): String = if (key == "lost_mode") "true" else ""
        }
        val resolver = VariableResolver(provider)
        val out = resolver.resolve(
            "Model={device_model} Net={wifi_ssid} Bat={battery}% ({charging}) Disk={storage_free} Up={uptime} Lost={var:lost_mode}",
            ExecutionContext()
        )
        assertEquals(
            "Model=OPPO CPH2487 Net=OfficeWifi Bat=64% (Charging (USB)) Disk=48.2 GB free Up=1d 3h 10m Lost=true",
            out
        )
        assertEquals("1d 2h 5m", VariableResolver.formatUptimeDuration((26 * 60 + 5) * 60_000L))
    }
}
