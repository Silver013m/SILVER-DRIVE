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
        val intakeAirTemperatureCelsius: Int? = null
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

    /** Returns standard Mode 01 PIDs advertised in response to 0100. */
    private suspend fun discoverSupportedPids(): Set<Int> {
        val response = command("0100")
        val bytes = responseBytes(response, "4100", 8) ?: return emptySet()
        val result = mutableSetOf<Int>()
        for (offset in 0 until 32) {
            val byteIndex = offset / 8
            val bitIndex = 7 - (offset % 8)
            if ((bytes[byteIndex] and (1 shl bitIndex)) != 0) {
                result.add(offset + 1)
            }
        }
        return result
    }

    suspend fun readLiveData(): LiveData = withContext(Dispatchers.IO) {
        check(socket?.isConnected == true) { "OBD adapter is not connected" }
        val supported = supportedPids ?: emptySet()

        fun has(pid: Int) = supported.contains(pid)

        LiveData(
            rpm = if (has(0x0C)) safePid("010C")?.takeIf { it.size >= 2 }
                ?.let { (it[0] * 256 + it[1]) / 4 } else null,
            coolantCelsius = if (has(0x05)) safePid("0105")?.firstOrNull()?.minus(40) else null,
            vehicleSpeedKmh = if (has(0x0D)) safePid("010D")?.firstOrNull() else null,
            engineLoadPercent = if (has(0x04)) safePid("0104")?.firstOrNull()
                ?.let { it * 100f / 255f } else null,
            intakeAirTemperatureCelsius = if (has(0x0F))
                safePid("010F")?.firstOrNull()?.minus(40) else null
        )
    }

    private suspend fun safePid(request: String): IntArray? =
        try { pid(request) } catch (_: Exception) { null }

    private suspend fun pid(request: String): IntArray? {
        val marker = when (request) {
            "010C" -> "410C"
            "0105" -> "4105"
            "010D" -> "410D"
            "0104" -> "4104"
            "010F" -> "410F"
            else -> return null
        }
        val response = command(request)
        val expectedBytes = if (request == "010C") 2 else 1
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
