package com.silver.drive

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Read-only generic OBD-II client for paired ELM327 Bluetooth Classic adapters.
 * It does not assume that a particular SIM2K-48VR calibration exposes every
 * standard PID. Manufacturer-specific/CNG functions are intentionally not guessed.
 */
class Obd2BluetoothClient(private val adapter: BluetoothAdapter) {
    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val RESPONSE_TIMEOUT_MS = 2500L
    }

    data class LiveData(
        val rpm: Int? = null,
        val coolantCelsius: Int? = null,
        val vehicleSpeedKmh: Int? = null,
        val engineLoadPercent: Float? = null,
        val intakeAirTemperatureCelsius: Int? = null,
        val intakeManifoldPressureKpa: Int? = null,
        val massAirFlowGramsPerSecond: Float? = null,
        val controlModuleVoltage: Float? = null,
        val timingAdvanceDegrees: Float? = null,
        val engineRuntimeSeconds: Int? = null
    )

    @Volatile private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    @Volatile private var supportedPids: Set<Int> = emptySet()
    @Volatile var protocolDescription: String = "Not connected"
        private set
    @Volatile var detectedProtocolCode: String = ""
        private set
    @Volatile var adapterIdentity: String = ""
        private set
    val supportedPidCount: Int get() = supportedPids.size

    // ELM327 protocol numbers: automatic first, then common OBD-II CAN/K-line variants.
    // These are transport choices, not guaranteed Cruise-specific diagnostic definitions.
    private val protocolCandidates = listOf("0", "6", "7", "8", "9", "5", "4", "3")

    @SuppressLint("MissingPermission")
    suspend fun connect(macAddress: String): String = withContext(Dispatchers.IO) {
        disconnect()
        val device: BluetoothDevice = adapter.getRemoteDevice(macAddress)
        val connected = device.createRfcommSocketToServiceRecord(SPP_UUID)
        try {
            adapter.cancelDiscovery()
            connected.connect()
            socket = connected
            input = connected.inputStream
            output = connected.outputStream

            // Configure the adapter before asking it to identify the ECU.
            command("ATZ")
            command("ATE0")
            command("ATL0")
            command("ATS0")
            command("ATH0")
            command("ATAT2")
            command("ATCAF1")
            command("ATCFC1")
            adapterIdentity = command("ATI").trim().ifBlank { "ELM327-compatible adapter" }

            // First let the adapter negotiate. If that fails, try common CAN and K-line
            // OBD-II transports explicitly. Unsupported modes are skipped safely.
            var detected = false
            for (candidate in protocolCandidates) {
                try {
                    command("ATSP$candidate")
                    delay(250)
                    val probe = command("0100")
                    val pids = responseBytes(probe, "4100", 8)
                    if (pids != null) {
                        supportedPids = decodeSupportedPids(pids)
                        detectedProtocolCode = command("ATDPN").trim().removePrefix("A")
                        protocolDescription = command("ATDP").trim().ifBlank {
                            "OBD-II protocol $candidate"
                        }
                        detected = true
                        break
                    }
                } catch (_: Exception) {
                    // Continue to the next standards-based transport candidate.
                }
            }
            if (!detected || supportedPids.isEmpty()) {
                throw IllegalStateException(
                    "No standard OBD-II response. ECU may need a Cruise-specific profile, " +
                        "a compatible adapter, or a different diagnostic interface."
                )
            }
            "${adapterIdentity} • ${protocolDescription}"
        } catch (error: Exception) {
            try { connected.close() } catch (_: Exception) { }
            socket = null
            input = null
            output = null
            supportedPids = emptySet()
            protocolDescription = "Not connected"
            throw error
        }
    }

    /** Decode a standard Mode 01 supported-PID bitmap. */
    private suspend fun decodeSupportedPids(firstBitmap: IntArray): Set<Int> {
        val result = mutableSetOf<Int>()
        var base = 0
        var bytes = firstBitmap
        repeat(8) {
            for (offset in 0 until 32) {
                val byteIndex = offset / 8
                val bitIndex = 7 - (offset % 8)
                if ((bytes[byteIndex] and (1 shl bitIndex)) != 0) {
                    result.add(base + offset + 1)
                }
            }
            if ((bytes[3] and 0x01) == 0) return result
            base += 0x20
            val pid = base.toString(16).uppercase().padStart(2, '0')
            bytes = responseBytes(command("01$pid"), "41$pid", 8) ?: return result
        }
        return result
    }

    /** Continue querying supported-PID ranges after the initial 0100 probe. */
    private suspend fun discoverSupportedPids(): Set<Int> {
        val result = mutableSetOf<Int>()
        var base = 0
        repeat(8) {
            val pid = base.toString(16).uppercase().padStart(2, '0')
            val bytes = responseBytes(command("01$pid"), "41$pid", 8) ?: return result
            for (offset in 0 until 32) {
                val byteIndex = offset / 8
                val bitIndex = 7 - (offset % 8)
                if ((bytes[byteIndex] and (1 shl bitIndex)) != 0) result.add(base + offset + 1)
            }
            if ((bytes[3] and 0x01) == 0) return result
            base += 0x20
        }
        return result
    }

    suspend fun readLiveData(): LiveData = withContext(Dispatchers.IO) {
        check(socket?.isConnected == true) { "OBD adapter is not connected" }
        val supported = supportedPids
        suspend fun bytes(pid: Int, count: Int = 1): IntArray? {
            if (pid !in supported) return null
            val request = "01" + pid.toString(16).uppercase().padStart(2, '0')
            return safePid(request, count)
        }
        val rpm = bytes(0x0C, 2)
        val maf = bytes(0x10, 2)
        val voltage = bytes(0x42, 2)
        val runtime = bytes(0x1F, 2)
        LiveData(
            rpm = rpm?.let { (it[0] * 256 + it[1]) / 4 },
            coolantCelsius = bytes(0x05)?.firstOrNull()?.minus(40),
            vehicleSpeedKmh = bytes(0x0D)?.firstOrNull(),
            engineLoadPercent = bytes(0x04)?.firstOrNull()?.let { it * 100f / 255f },
            intakeAirTemperatureCelsius = bytes(0x0F)?.firstOrNull()?.minus(40),
            intakeManifoldPressureKpa = bytes(0x0B)?.firstOrNull(),
            massAirFlowGramsPerSecond = maf?.let { (it[0] * 256 + it[1]) / 100f },
            controlModuleVoltage = voltage?.let { (it[0] * 256 + it[1]) / 1000f },
            timingAdvanceDegrees = bytes(0x0E)?.firstOrNull()?.let { it / 2f - 64f },
            engineRuntimeSeconds = runtime?.let { it[0] * 256 + it[1] }
        )
    }

    /** Stored emission-related DTCs (Mode 03); read-only. */
    suspend fun readTroubleCodes(): List<String> = readDtcMode("03", "43")

    /** Pending/intermittent emission-related DTCs (Mode 07); read-only. */
    suspend fun readPendingTroubleCodes(): List<String> = readDtcMode("07", "47")

    /** Permanent emission-related DTCs (Mode 0A); read-only. */
    suspend fun readPermanentTroubleCodes(): List<String> = readDtcMode("0A", "4A")

    private suspend fun readDtcMode(request: String, responseService: String): List<String> =
        withContext(Dispatchers.IO) {
            check(socket?.isConnected == true) { "OBD adapter is not connected" }
            val response = command(request)
            if (response.contains("NO DATA", true)) return@withContext emptyList()
            val hex = response.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
            val start = hex.indexOf(responseService)
            if (start < 0) return@withContext emptyList()
            val data = hex.substring(start + responseService.length)
            val codes = mutableListOf<String>()
            var index = 0
            while (index + 4 <= data.length) {
                val first = data.substring(index, index + 2).toIntOrNull(16) ?: break
                val second = data.substring(index + 2, index + 4).toIntOrNull(16) ?: break
                index += 4
                if (first == 0 && second == 0) continue
                val prefix = when ((first and 0xC0) shr 6) {
                    0 -> 'P'; 1 -> 'C'; 2 -> 'B'; else -> 'U'
                }
                val digit = (first and 0x30) shr 4
                codes.add("$prefix$digit${(first and 0x0F).toString(16).uppercase()}${(second shr 4).toString(16).uppercase()}${(second and 0x0F).toString(16).uppercase()}")
            }
            codes.distinct()
        }

    /**
     * Reads a limited generic Mode 02 freeze-frame snapshot.
     * Availability depends on the ECU and the captured frame; missing values are omitted.
     */
    suspend fun readFreezeFrame(): Map<String, String> = withContext(Dispatchers.IO) {
        check(socket?.isConnected == true) { "OBD adapter is not connected" }
        val fields = linkedMapOf<String, String>()
        val requests = listOf(
            Triple(0x04, "Engine load", 1),
            Triple(0x05, "Coolant °C", 1),
            Triple(0x0C, "RPM", 2),
            Triple(0x0D, "Vehicle speed km/h", 1),
            Triple(0x0F, "Intake air °C", 1),
            Triple(0x0B, "Manifold pressure kPa", 1)
        )
        for ((pid, label, byteCount) in requests) {
            try {
                val pidHex = pid.toString(16).uppercase().padStart(2, '0')
                val response = command("02$pidHex" + "00")
                val values = responseBytes(response, "42$pidHex", byteCount * 2) ?: continue
                val value = when (pid) {
                    0x04 -> "${(values[0] * 100f / 255f).toInt()}%"
                    0x05, 0x0F -> "${values[0] - 40} °C"
                    0x0C -> "${(values[0] * 256 + values[1]) / 4} rpm"
                    else -> values[0].toString()
                }
                fields[label] = value
            } catch (_: Exception) { /* unsupported freeze-frame PID */ }
        }
        fields
    }

    private suspend fun safePid(request: String, count: Int): IntArray? =
        try { pid(request, count) } catch (_: Exception) { null }

    private suspend fun pid(request: String, count: Int): IntArray? {
        val pidHex = request.takeLast(2).uppercase()
        val response = command(request)
        return responseBytes(response, "41$pidHex", count * 2)
    }

    private fun responseBytes(response: String, marker: String, hexChars: Int): IntArray? {
        if (listOf("NO DATA", "UNABLE", "STOPPED", "ERROR", "?").any { response.contains(it, true) }) return null
        val hex = response.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val start = hex.indexOf(marker)
        if (start < 0) return null
        val dataStart = start + marker.length
        if (hex.length < dataStart + hexChars) return null
        return (0 until hexChars step 2).map {
            hex.substring(dataStart + it, dataStart + it + 2).toIntOrNull(16) ?: return null
        }.toIntArray()
    }

    private suspend fun command(value: String): String {
        val out = output ?: error("OBD adapter is not connected")
        val stream = input ?: error("OBD adapter is not connected")
        out.write((value + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        val result = StringBuilder()
        val buffer = ByteArray(128)
        val deadline = System.nanoTime() + RESPONSE_TIMEOUT_MS * 1_000_000L
        while (System.nanoTime() < deadline) {
            val available = stream.available()
            if (available > 0) {
                val count = stream.read(buffer, 0, minOf(buffer.size, available))
                if (count < 0) break
                for (i in 0 until count) {
                    val ch = buffer[i].toInt().toChar()
                    if (ch == '>') return result.toString()
                    result.append(ch)
                }
            } else delay(10)
        }
        if (result.isNotEmpty()) return result.toString()
        error("OBD response timeout for $value")
    }

    fun disconnect() {
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        input = null
        output = null
        supportedPids = emptySet()
        protocolDescription = "Not connected"
        detectedProtocolCode = ""
        adapterIdentity = ""
    }
}
