package com.silver.drive

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID

/**
 * Basic ELM327 Bluetooth Classic (SPP) client.
 *
 * This talks to a paired adapter, not directly to the vehicle ECU.
 * Supported PIDs vary by ECU/protocol. A successful Bluetooth connection
 * does not guarantee that the SIM2K-48VR accepts generic OBD-II requests.
 */
class Obd2BluetoothClient(
    private val adapter: BluetoothAdapter
) {
    companion object {
        private val SPP_UUID: UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    data class LiveData(
        val rpm: Int? = null,
        val coolantCelsius: Int? = null,
        val vehicleSpeedKmh: Int? = null,
        val engineLoadPercent: Float? = null,
        val intakeAirTemperatureCelsius: Int? = null
    )

    @Volatile private var socket: BluetoothSocket? = null
    private var reader: BufferedReader? = null
    private var output: OutputStream? = null

    @SuppressLint("MissingPermission")
    suspend fun connect(macAddress: String): String = withContext(Dispatchers.IO) {
        disconnect()
        val device: BluetoothDevice = adapter.getRemoteDevice(macAddress)
        val connected = device.createRfcommSocketToServiceRecord(SPP_UUID)
        adapter.cancelDiscovery()
        connected.connect()
        socket = connected
        reader = BufferedReader(InputStreamReader(connected.inputStream))
        output = connected.outputStream

        val identity = command("ATI")
        command("ATE0")
        command("ATL0")
        command("ATS0")
        command("ATH0")
        command("ATSP0")
        identity.ifBlank { "ELM327 adapter connected" }
    }

    suspend fun readLiveData(): LiveData = withContext(Dispatchers.IO) {
        check(socket?.isConnected == true) { "OBD adapter is not connected" }
        val rpmBytes = pid("010C")
        val coolantBytes = pid("0105")
        val speedBytes = pid("010D")
        val loadBytes = pid("0104")
        val intakeAirBytes = pid("010F")

        LiveData(
            rpm = rpmBytes?.takeIf { it.size >= 2 }?.let { (it[0] * 256 + it[1]) / 4 },
            coolantCelsius = coolantBytes?.firstOrNull()?.minus(40),
            vehicleSpeedKmh = speedBytes?.firstOrNull(),
            engineLoadPercent = loadBytes?.firstOrNull()?.let { it * 100f / 255f },
            intakeAirTemperatureCelsius = intakeAirBytes?.firstOrNull()?.minus(40)
        )
    }

    private fun pid(request: String): IntArray? {
        val response = command(request)
        if (response.contains("NO DATA", true) ||
            response.contains("UNABLE", true) ||
            response.contains("STOPPED", true) ||
            response.contains("?", true)) return null

        val hex = response.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val marker = when (request) {
            "010C" -> "410C"
            "0105" -> "4105"
            "010D" -> "410D"
            "0104" -> "4104"
            "010F" -> "410F"
            else -> return null
        }
        val start = hex.indexOf(marker)
        if (start < 0) return null
        val dataStart = start + marker.length
        val needed = if (request == "010C") 4 else 2
        if (hex.length < dataStart + needed) return null
        return (0 until needed step 2).map {
            hex.substring(dataStart + it, dataStart + it + 2).toInt(16)
        }.toIntArray()
    }

    private fun command(value: String): String {
        val out = output ?: error("OBD adapter is not connected")
        val input = reader ?: error("OBD adapter is not connected")
        out.write((value + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        val result = StringBuilder()
        // ELM327 terminates each response with '>'; read until prompt.
        while (true) {
            val ch = input.read()
            if (ch < 0 || ch.toChar() == '>') break
            result.append(ch.toChar())
        }
        return result.toString().replace("\r", " ").replace("\n", " ").trim()
    }

    fun disconnect() {
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        reader = null
        output = null
    }
}
