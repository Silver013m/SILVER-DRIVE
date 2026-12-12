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
 * ELM327 Bluetooth Classic (SPP) client.
 *
 * A Bluetooth connection is not proof that the vehicle ECU supports generic
 * OBD-II. Only PIDs advertised by the ECU are queried. Vehicle-specific CNG
 * data may require manufacturer-specific diagnostics and is not inferred here.
 */
class Obd2BluetoothClient(
    private val adapter: BluetoothAdapter
) {
    companion object {
        private val SPP_UUID: UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val RESPONSE_TIMEOUT_MS = 3_000L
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
    @Volatile private var supportedPids: Set<Int>? = null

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

            val identity = command("ATI")
            command("ATE0")
            command("ATL0")
            command("ATS0")
            command("ATH0")
            command("ATSP0")
            supportedPids = discoverSupportedPids()
            identity.ifBlank { "ELM327 adapter connected" }
        } catch (error: Exception) {
            try { connected.close() } catch (_: Exception) { }
            socket = null
            input = null
            output = null
            supportedPids = null
            throw error
        }
    }

    /**
     * Reads the standard Mode 01 support bitmaps in 32-PID pages.
     * The continuation bit is PID base+32 (the least-significant bit
     * of the fourth bitmap byte). Only advertised PIDs are queried.
     */
    private suspend fun discoverSupportedPids(): Set<Int> {
        val result = mutableSetOf<Int>()
        var base = 0
        repeat(8) {
            val commandPid = base.toString(16).uppercase().padStart(2, '0')
            val marker = "41$commandPid"
            val response = command("01$commandPid")
            val bytes = responseBytes(response, marker, 8) ?: return result
            for (offset in 0 until 32) {
                val byteIndex = offset / 8
                val bitIndex = 7 - (offset % 8)
                if ((bytes[byteIndex] and (1 shl bitIndex)) != 0) {
                    result.add(base + offset + 1)
                }
            }
            val hasNextPage = (bytes[3] and 0x01) != 0
            if (!hasNextPage) return result
            base += 0x20
        }
        return result
    }

    suspend fun readLiveData(): LiveData = withContext(Dispatchers.IO) {
        check(socket?.isConnected == true) { "OBD adapter is not connected" }
        val supported = supportedPids ?: emptySet()
        fun has(pid: Int) = supported.contains(pid)
        suspend fun bytes(pid: Int, count: Int = 1): IntArray? =
            if (has(pid)) safePid("01" + pid.toString(16).uppercase().padStart(2, '0'))
                ?.takeIf { it.size >= count } else null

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

    private suspend fun safePid(request: String): IntArray? =
        try { pid(request) } catch (_: Exception) { null }

    private suspend fun pid(request: String): IntArray? {
        val pidHex = request.takeLast(2).uppercase()
        val marker = "41$pidHex"
        val expectedBytes = when (pidHex) {
            "0C", "10", "1F", "42" -> 2
            "04", "05", "0D", "0E", "0B", "0F" -> 1
            else -> return null
        }
        val response = command(request)
        return responseBytes(response, marker, expectedBytes * 2)
    }

    private fun responseBytes(response: String, marker: String, hexChars: Int): IntArray? {
        if (response.contains("NO DATA", true) ||
            response.contains("UNABLE", true) ||
            response.contains("STOPPED", true) ||
            response.contains("?", true) ||
            response.contains("ERROR", true)) return null

        val hex = response.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val start = hex.indexOf(marker)
        if (start < 0) return null
        val dataStart = start + marker.length
        if (hex.length < dataStart + hexChars) return null
        return (0 until hexChars step 2).map {
            hex.substring(dataStart + it, dataStart + it + 2).toIntOrNull(16) ?: return null
        }.toIntArray()
    }

    /**
     * Reads asynchronously from available bytes so a missing ELM prompt cannot
     * leave a worker blocked forever. A timeout is reported to the caller.
     */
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
                for (index in 0 until count) {
                    val ch = buffer[index].toInt().toChar()
                    if (ch == '>') return result.toString()
                    result.append(ch)
                }
            } else {
                delay(10)
            }
        }
        if (result.isNotEmpty()) return result.toString()
        error("OBD response timeout for $value")
    }

    fun disconnect() {
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        input = null
        output = null
        supportedPids = null
    }
}
