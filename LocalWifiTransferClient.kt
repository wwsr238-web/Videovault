package com.example.data.transfer

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class DiscoveredPeer(
    val serviceName: String,
    val hostIp: String,
    val port: Int
)

data class RemotePeerVideo(
    val videoId: String,
    val title: String,
    val originalFileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val checksumSha256: String
)

class LocalWifiTransferClient(context: Context) {
    private val appContext = context.applicationContext
    private val nsdManager by lazy { appContext.getSystemService(Context.NSD_SERVICE) as NsdManager }

    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun startDiscovery() {
        if (_isDiscovering.value) return
        _peers.value = emptyList()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isDiscovering.value = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_videovault")) return
                @Suppress("DEPRECATION")
                nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        Log.w(TAG, "Resolve failed: $errorCode")
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val host = serviceInfo.host?.hostAddress ?: return
                        val port = serviceInfo.port
                        val item = DiscoveredPeer(
                            serviceName = serviceInfo.serviceName,
                            hostIp = host,
                            port = port
                        )
                        val updated = _peers.value.filterNot {
                            it.hostIp == item.hostIp && it.port == item.port
                        } + item
                        _peers.value = updated
                    }
                })
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _peers.value = _peers.value.filterNot { it.serviceName == service.serviceName }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isDiscovering.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(
                LocalWifiTransferServer.NSD_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener
            )
        }.onFailure {
            Log.w(TAG, "Failed to start NSD discovery: ${it.message}")
            _isDiscovering.value = false
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        _isDiscovering.value = false
    }

    suspend fun fetchManifest(
        hostIp: String,
        port: Int,
        pin: String
    ): Result<List<RemotePeerVideo>> = withContext(Dispatchers.IO) {
        try {
            val cleanHost = hostIp.trim()
            require(cleanHost.isNotEmpty() && port in 1..65535) { "Enter valid host IP and port" }
            val url = URL("http://$cleanHost:$port/manifest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 10000
                requestMethod = "GET"
                setRequestProperty("X-Vault-Pin", pin.trim())
            }
            try {
                val code = conn.responseCode
                if (code == 401) {
                    return@withContext Result.failure(IllegalArgumentException("Incorrect 6-digit pairing PIN"))
                }
                if (code !in 200..299) {
                    return@withContext Result.failure(IllegalStateException("Peer returned HTTP $code"))
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(body)
                val list = buildList {
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.getJSONObject(i)
                        add(
                            RemotePeerVideo(
                                videoId = obj.getString("videoId"),
                                title = obj.getString("title"),
                                originalFileName = obj.getString("originalFileName"),
                                mimeType = obj.optString("mimeType", "video/mp4"),
                                sizeBytes = obj.getLong("sizeBytes"),
                                durationMs = obj.optLong("durationMs", 0L),
                                checksumSha256 = obj.optString("checksumSha256", "")
                            )
                        )
                    }
                }
                Result.success(list)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadVideoResumable(
        hostIp: String,
        port: Int,
        pin: String,
        videoId: String,
        targetFile: File,
        partFile: File,
        expectedSize: Long,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            val resumeOffset = if (expectedSize > 0L && existingBytes in 1 until expectedSize) {
                existingBytes
            } else {
                if (partFile.exists()) partFile.delete()
                0L
            }

            val url = URL("http://${hostIp.trim()}:$port/video/$videoId")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 30000
                requestMethod = "GET"
                setRequestProperty("X-Vault-Pin", pin.trim())
                if (resumeOffset > 0L) {
                    setRequestProperty("Range", "bytes=$resumeOffset-")
                }
            }

            try {
                val code = conn.responseCode
                if (code == 401) {
                    return@withContext Result.failure(IllegalArgumentException("Incorrect pairing PIN"))
                }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    return@withContext Result.failure(IllegalStateException("Transfer failed with HTTP $code"))
                }

                val append = code == HttpURLConnection.HTTP_PARTIAL && resumeOffset > 0L
                var totalDownloaded = if (append) resumeOffset else 0L
                val totalExpected = expectedSize.coerceAtLeast(conn.contentLengthLong + totalDownloaded)

                onProgress(totalDownloaded, totalExpected)

                conn.inputStream.use { input ->
                    FileOutputStream(partFile, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            totalDownloaded += read
                            onProgress(totalDownloaded, totalExpected)
                        }
                        output.fd.sync()
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                check(partFile.renameTo(targetFile)) { "Failed to finalize transferred video." }
                Result.success(targetFile)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private companion object {
        const val TAG = "LocalWifiClient"
    }
}
