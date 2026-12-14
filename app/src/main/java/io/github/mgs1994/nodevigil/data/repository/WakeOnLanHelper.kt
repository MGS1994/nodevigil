package io.github.mgs1994.nodevigil.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

object WakeOnLanHelper {
    suspend fun sendMagicPacket(
        macAddress: String,
        broadcastIp: String = "255.255.255.255",
        port: Int = 9
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = macAddress.replace(Regex("[^0-9a-fA-F]"), "")
            require(clean.length == 12) { "Invalid MAC address: $macAddress" }
            val macBytes = ByteArray(6) { i ->
                clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            val packet = ByteArray(6 + 16 * 6)
            for (i in 0 until 6) packet[i] = 0xFF.toByte()
            for (i in 0 until 16) {
                System.arraycopy(macBytes, 0, packet, 6 + i * 6, 6)
            }
            val targetIp = broadcastIp.trim().ifBlank { "255.255.255.255" }
            val addr = InetAddress.getByName(targetIp)
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.send(DatagramPacket(packet, packet.size, addr, port))
            }
            "Wake-on-LAN packet sent to $macAddress"
        }
    }
}
