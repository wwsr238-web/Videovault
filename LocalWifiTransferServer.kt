package com.example.data.transfer

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import com.example.data.local.LocalVideoDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest

data class WifiServerState(
    val isRunning: Boolean = false,
    val hostIp: String = "",
    val port: Int = 0,
    val pin: String = "",
    val deviceName: String = "",
    val activeTransfers: Int = 0,
    val statusMessage: String? = null
)

class LocalWifiTransferServer(
    private val context: Context,
    private val localVideoDao: LocalVideoDao
) {
    private val appContext = context.applicationContext
    private val nsdManager by lazy { appContext.getSystemService(Context.NSD_SERVICE) as NsdManager }

    private val _state = MutableStateFlow(WifiServerState())
    val state: StateFlow<WifiServerState> = _state.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    fun start(
        scope: CoroutineScope,
        userId: String,
        deviceName: String,
        pin: String
    ) {
        if (_state.value.isRunning) return
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = ServerSocket(0)
                serverSocket = socket
                val port = socket.localPort
                val ip = findLocalIpv4Address() ?: "0.0.0.0"

                _state.value = WifiServerState(
                    isRunning = true,
                    hostIp = ip,
                    port = port,
                    pin = pin,
                    deviceName = deviceName,
                    statusMessage = "Ready for local Wi-Fi transfer"
                )
                registerNsdService(deviceName, port)

                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) {
                        handleClient(client, userId, pin)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Local Wi-Fi transfer server error", e)
                _state.value = _state.value.copy(
                    isRunning = false,
                    statusMessage = e.localizedMessage ?: "Failed to start local server"
                )
            }
        }
    }

    fun stop() {
        unregisterNsdService()
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        _state.value = WifiServerState(isRunning = false)
    }

    private suspend fun handleClient(client: Socket, userId: String, expectedPin: String) {
        client.use { sock ->
            sock.soTimeout = 30_000
            val reader = BufferedReader(InputStreamReader(BufferedInputStream(sock.getInputStream())))
            val out = BufferedOutputStream(sock.getOutputStream())

            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2 || parts[0] != "GET") {
                sendTextResponse(out, 405, "Method Not Allowed", "Only GET supported")
                return
            }
            val path = parts[1]

            var suppliedPin = ""
            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim().lowercase()
                    val value = line.substring(idx + 1).trim()
                    when (key) {
                        "x-vault-pin" -> suppliedPin = value
                        "range" -> rangeHeader = value
                    }
                }
            }

            if (!MessageDigest.isEqual(suppliedPin.toByteArray(), expectedPin.toByteArray())) {
                sendTextResponse(out, 401, "Unauthorized", "Invalid pairing PIN")
                return
            }

            if (path == "/manifest") {
                val videos = localVideoDao.getAllForUserOnce(userId)
                    .filter { File(it.localFilePath).exists() }
                val jsonArray = JSONArray()
                videos.forEach { v ->
                    jsonArray.put(
                        JSONObject().apply {
                            put("videoId", v.videoId)
                            put("title", v.title)
                            put("originalFileName", v.originalFileName)
                            put("mimeType", v.mimeType)
                            put("sizeBytes", File(v.localFilePath).length())
                            put("durationMs", v.durationMs)
                            put("checksumSha256", v.checksumSha256)
                        }
                    )
                }
                val body = jsonArray.toString().toByteArray(Charsets.UTF_8)
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/json\r\n")
                    append("Content-Length: ${body.size}\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.US_ASCII))
                out.write(body)
                out.flush()
                return
            }

            if (path.startsWith("/video/")) {
                val videoId = path.removePrefix("/video/").substringBefore('?')
                if (!videoId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                    sendTextResponse(out, 400, "Bad Request", "Invalid video ID")
                    return
                }
                val entity = localVideoDao.getById(videoId)
                if (entity == null || entity.ownerUserId != userId) {
                    sendTextResponse(out, 404, "Not Found", "Video not found")
                    return
                }
                val file = File(entity.localFilePath)
                if (!file.exists()) {
                    sendTextResponse(out, 404, "Not Found", "Offline file missing")
                    return
                }
                val totalLen = file.length()
                val startByte = parseRangeStart(rangeHeader, totalLen)
                val contentLen = (totalLen - startByte).coerceAtLeast(0L)

                _state.value = _state.value.copy(activeTransfers = _state.value.activeTransfers + 1)
                try {
                    val headers = buildString {
                        if (startByte > 0L) {
                            append("HTTP/1.1 206 Partial Content\r\n")
                            append("Content-Range: bytes $startByte-${totalLen - 1}/$totalLen\r\n")
                        } else {
                            append("HTTP/1.1 200 OK\r\n")
                        }
                        append("Content-Type: ${entity.mimeType}\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Length: $contentLen\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray(Charsets.US_ASCII))

                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(startByte)
                        val buf = ByteArray(64 * 1024)
                        var remaining = contentLen
                        while (remaining > 0) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val read = raf.read(buf, 0, toRead)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            remaining -= read
                        }
                    }
                    out.flush()
                } finally {
                    _state.value = _state.value.copy(
                        activeTransfers = (_state.value.activeTransfers - 1).coerceAtLeast(0)
                    )
                }
                return
            }

            sendTextResponse(out, 404, "Not Found", "Unknown endpoint")
        }
    }

    private fun parseRangeStart(rangeHeader: String?, totalLength: Long): Long {
        if (rangeHeader.isNullOrBlank()) return 0L
        val match = Regex("bytes=(\\d+)-").find(rangeHeader) ?: return 0L
        val start = match.groupValues[1].toLongOrNull() ?: return 0L
        return start.coerceIn(0L, (totalLength - 1L).coerceAtLeast(0L))
    }

    private fun sendTextResponse(out: BufferedOutputStream, code: Int, reason: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $reason\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun registerNsdService(deviceName: String, port: Int) {
        unregisterNsdService()
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "VideoVault-${deviceName.take(24)}"
            serviceType = NSD_SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                Log.d(TAG, "NSD registered: ${info.serviceName} on port $port")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD registration failed: $errorCode")
            }

            override fun onServiceUnregistered(arg0: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        runCatching {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.w(TAG, "Unable to register NSD service: ${it.message}")
        }
    }

    private fun unregisterNsdService() {
        registrationListener?.let { listener ->
            runCatching { nsdManager.unregisterService(listener) }
        }
        registrationListener = null
    }

    private fun findLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = mutableListOf<String>()
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            candidates.add(ip)
                        }
                    }
                }
            }
            candidates.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val NSD_SERVICE_TYPE = "_videovault._tcp."
        private const val TAG = "LocalWifiServer"
    }
}
