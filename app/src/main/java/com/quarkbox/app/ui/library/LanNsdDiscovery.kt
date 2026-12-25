package com.quarkbox.app.ui.library

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

data class DiscoveredLanDevice(
    val name: String,
    val host: String,
    val port: Int
)

interface LanDiscoveryHandle {
    fun stop()
}

/**
 * 基于 Android 原生 [NsdManager] 的一次性局域网设备发现（_smb._tcp. / _webdav._tcp.）。
 *
 * - 不修改任何底层协议代码，不常驻占用；
 * - 到达 [timeoutMs] 自动停止发现，也支持通过 [LanDiscoveryHandle.stop] 在退出页面时提前停止；
 * - 扫到设备时回调 [onFound]（已去重），未扫到时不编造任何设备。
 */
fun discoverLanServices(
    context: Context,
    serviceType: String,
    timeoutMs: Long = 5000L,
    onFound: (DiscoveredLanDevice) -> Unit,
    onFinished: (Boolean) -> Unit
): LanDiscoveryHandle {
    val mainHandler = Handler(Looper.getMainLooper())
    val stopped = AtomicBoolean(false)
    val seen = LinkedHashSet<String>()
    val resolveQueue = ArrayDeque<NsdServiceInfo>()
    var resolving = false

    val nsd = runCatching {
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }.getOrNull()

    if (nsd == null) {
        mainHandler.post { onFinished(false) }
        return object : LanDiscoveryHandle {
            override fun stop() {}
        }
    }

    var discoveryListener: NsdManager.DiscoveryListener? = null
    val timeoutRunnable = Runnable {
        if (stopped.compareAndSet(false, true)) {
            discoveryListener?.let { listener ->
                runCatching { nsd.stopServiceDiscovery(listener) }
            }
            onFinished(true)
        }
    }

    fun resolveNext() {
        if (stopped.get() || resolving) return
        val next = resolveQueue.pollFirst() ?: return
        resolving = true
        runCatching {
            nsd.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                        mainHandler.post {
                            resolving = false
                            resolveNext()
                        }
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val host = serviceInfo.host?.hostAddress.orEmpty().trim()
                        val port = serviceInfo.port
                        val name = serviceInfo.serviceName.orEmpty().ifBlank { host }
                        mainHandler.post {
                            resolving = false
                            if (!stopped.get() && host.isNotBlank() && port in 1..65535) {
                                val key = "$host:$port"
                                if (seen.add(key)) {
                                    onFound(DiscoveredLanDevice(name = name, host = host, port = port))
                                }
                            }
                            resolveNext()
                        }
                    }
                }
            )
        }.onFailure {
            mainHandler.post {
                resolving = false
                resolveNext()
            }
        }
    }

    val listener = object : NsdManager.DiscoveryListener {
        override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
            mainHandler.removeCallbacks(timeoutRunnable)
            if (stopped.compareAndSet(false, true)) {
                runCatching { nsd.stopServiceDiscovery(this) }
                mainHandler.post { onFinished(false) }
            }
        }

        override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
            mainHandler.removeCallbacks(timeoutRunnable)
            stopped.set(true)
        }

        override fun onDiscoveryStarted(regType: String?) {}
        override fun onDiscoveryStopped(serviceType: String?) {}

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            if (stopped.get()) return
            mainHandler.post {
                if (!stopped.get()) {
                    resolveQueue.addLast(serviceInfo)
                    resolveNext()
                }
            }
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
    }
    discoveryListener = listener

    val started = runCatching {
        nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
    }.isSuccess

    if (!started) {
        stopped.set(true)
        mainHandler.post { onFinished(false) }
        return object : LanDiscoveryHandle {
            override fun stop() {}
        }
    }

    mainHandler.postDelayed(timeoutRunnable, timeoutMs)

    return object : LanDiscoveryHandle {
        override fun stop() {
            mainHandler.removeCallbacks(timeoutRunnable)
            if (stopped.compareAndSet(false, true)) {
                runCatching { nsd.stopServiceDiscovery(listener) }
            }
        }
    }
}
