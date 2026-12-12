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
    val supportedPidCount: Int get() = supportedPids.size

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
            command("ATAT1")
            command("ATSP0") // automatic protocol detection
            val identity = command("ATI").trim()
            protocolDescription = command("ATDP").trim().ifBlank { "Protocol auto" }
            supportedPids = discoverSupportedPids()
            if (supportedPids.isEmpty()) {
                throw IllegalStateException("Adapter connected, but ECU did not report standard OBD-II PIDs")
            }
            "${identity.ifBlank { "ELM327" }} • ${protocolDescription}"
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

    /** Read the Mode 01 PID support bitmaps. */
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

    /** Read stored emission-related DTCs (Mode 03). This method never clears codes. */
    suspend fun readTroubleCodes(): List<String> = withContext(Dispatchers.IO) {
        check(socket?.isConnected == true) { "OBD adapter is not connected" }
        val response = command("03")
        if (response.contains("NO DATA", true)) return@withContext emptyList()
        val hex = response.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val start = hex.indexOf("43")
        if (start < 0) return@withContext emptyList()
        val data = hex.substring(start + 2)
        val codes = mutableListOf<String>()
        var index = 0
        while (index + 4 <= data.length) {
            val a = data.substring(index, index + 2).toIntOrNull(16) ?: break
            val b = data.substring(index + 2, index + 4).toIntOrNull(16) ?: break
            index += 4
            if (a == 0 && b == 0) continue
            val prefix = when ((a and 0xC0) shr 6) {
                0 -> 'P'; 1 -> 'C'; 2 -> 'B'; else -> 'U'
            }
            val digit = (a and 0x30) shr 4
            codes.add("$prefix$digit${(a and 0x0F).toString(16).uppercase()}${(b shr 4).toString(16).uppercase()}${(b and 0x0F).toString(16).uppercase()}")
        }
        codes.distinct()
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
    }
}
