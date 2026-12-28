package io.github.powerlite.cloud

import org.json.JSONException
import org.json.JSONObject

/** Candidate field mapping for Power 1000. V2 support requires an authorized reference payload. */
data class Telemetry(
    val batteryPercent: Double?,
    val celsius: Double?,
    val remainingMinutes: Long?,
    val inputW: Double?,
    val outputW: Double?
) {
    companion object {
        fun decode(payload: String): Telemetry? {
            if (payload.length > 65536) return null
            val host = try {
                JSONObject(payload).optJSONObject("host") ?: return null
            } catch (_: JSONException) {
                return null
            }
            val battery = host.optJSONObject("battery")
            val power = host.optJSONObject("power_info")
            val minutes = battery.number("remain_time")?.takeIf {
                it >= 0 && it < Long.MAX_VALUE.toDouble() && it % 1 == 0.0
            }
            val result = Telemetry(
                battery.number("charge_pct")?.takeIf { it in 0.0..10000.0 }?.div(100),
                battery.number("temp")?.div(100),
                minutes?.toLong(),
                power.number("input")?.takeIf { it >= 0 },
                power.number("output")?.takeIf { it >= 0 }
            )
            return result.takeUnless {
                it.batteryPercent == null && it.celsius == null && it.remainingMinutes == null &&
                    it.inputW == null && it.outputW == null
            }
        }

        private fun JSONObject?.number(key: String) =
            (this?.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() }
    }
}

/** Device identity and ordering must come from a trusted transport, never the display name. */
class Device(val id: String, val model: String, val allowsAc: Boolean) {
    init { require(id.isNotBlank()) }
}

data class Snapshot(
    val deviceId: String,
    val sequence: Long,
    val observedAtMs: Long,
    val online: Boolean,
    val telemetry: Telemetry?,
    val acEnabled: Boolean?
)

class BoundDevices(devices: List<Device>) {
    private val allowed = devices.filter { it.model == "DJI Power 1000 V2" }.associateBy { it.id }
    init { require(devices.distinctBy { it.id }.size == devices.size) }

    fun list() = allowed.values.toList()

    private val states = mutableMapOf<String, Snapshot>()
    @Synchronized fun accept(sample: Snapshot): Boolean {
        if (sample.deviceId !in allowed || sample.observedAtMs < 0 || sample.sequence < 0) return false
        val previous = states[sample.deviceId]
        if (previous != null && (sample.sequence <= previous.sequence ||
                sample.observedAtMs < previous.observedAtMs)) return false
        states[sample.deviceId] = sample
        return true
    }

    @Synchronized fun latest(id: String) = states[id]
}
