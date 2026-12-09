package es.dinamicas.karoo.ant

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import com.dsi.ant.AntService
import com.dsi.ant.channel.AntChannel
import com.dsi.ant.channel.Capabilities
import com.dsi.ant.channel.IAntChannelEventHandler
import com.dsi.ant.channel.PredefinedNetwork
import com.dsi.ant.message.ChannelId
import com.dsi.ant.message.ChannelType
import com.dsi.ant.message.ExtendedAssignment
import com.dsi.ant.message.ExtendedData
import com.dsi.ant.message.LibConfig
import com.dsi.ant.message.fromant.BroadcastDataMessage
import com.dsi.ant.message.fromant.MessageFromAntType
import com.dsi.ant.message.ipc.AntMessageParcel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

/** Medidor de potencia ANT+ visto durante la búsqueda. */
data class FoundMeter(
    val deviceNumber: Int,
    val manufacturerId: Int? = null,
    val batteryStatus: Int? = null,
    val sendsDynamics: Boolean = false,
) {
    val label: String
        get() {
            val brand = when (manufacturerId) {
                null -> "Medidor de potencia"
                AntPages.MANUFACTURER_FAVERO -> "Favero Assioma"
                1 -> "Garmin"
                else -> "Fabricante $manufacturerId"
            }
            return "$brand · nº $deviceNumber"
        }
}

/**
 * Búsqueda de medidores de potencia ANT+ con un único canal comodín en modo de búsqueda en segundo plano
 * (como hace el propio Karoo). Cada difusión trae el identificador de canal extendido, del que se saca el
 * número de dispositivo. Adaptado de RawAntScanChannel de KPower (licencia MIT).
 */
class AntScanner(
    private val context: Context,
    private val onUpdate: (Map<Int, FoundMeter>) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile private var channel: AntChannel? = null
    @Volatile private var stopped = false
    private val found = LinkedHashMap<Int, FoundMeter>()

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || stopped) return
            val service = AntService(binder)
            scope.launch { open(service) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            channel = null
        }
    }

    fun start() {
        stopped = false
        val ok = runCatching { AntService.bindService(context, conn) }.getOrDefault(false)
        if (!ok) onError("No se encuentra el servicio ANT del Karoo")
    }

    private suspend fun open(service: AntService) {
        val ch = try {
            service.channelProvider.acquireChannel(
                context,
                PredefinedNetwork.ANT_PLUS,
                Capabilities().apply { supportBackgroundScanning(true) },
            )
        } catch (e: Throwable) {
            Timber.w(e, "ANT scan: sin canal")
            onError("No hay canales ANT+ libres; inténtalo de nuevo en unos segundos")
            return
        }
        try {
            ch.setChannelEventHandler(handlerFor(ch))
            ch.assign(ChannelType.SLAVE_RECEIVE_ONLY, ExtendedAssignment().apply { enableBackgroundScanning() })
            ch.setRfFrequency(DynamicsAntChannel.ANT_PLUS_RF)
            runCatching { ch.setAdapterWideLibConfig(LibConfig(true, false, false)) }
            ch.setChannelId(ChannelId(0, 0, 0))
            if (stopped) {
                release(ch)
                return
            }
            ch.open()
            channel = ch
        } catch (e: Throwable) {
            release(ch)
            Timber.w(e, "ANT scan: fallo al abrir")
            onError("No se pudo iniciar la búsqueda ANT+")
        }
    }

    private fun handlerFor(ch: AntChannel) = object : IAntChannelEventHandler {
        override fun onReceiveMessage(type: MessageFromAntType?, msg: AntMessageParcel?) {
            if (msg == null || type != MessageFromAntType.BROADCAST_DATA) return
            runCatching {
                val bdm = BroadcastDataMessage(msg)
                val ed = ExtendedData(bdm)
                if (!ed.hasChannelId()) return@runCatching
                val cid = ed.channelId
                if ((cid.deviceType and 0x7F) != DynamicsAntChannel.BIKE_POWER_DEVICE_TYPE) return@runCatching
                val dn = cid.deviceNumber
                val payload = bdm.payload
                synchronized(found) {
                    var m = found[dn] ?: FoundMeter(dn)
                    AntPages.parseManufacturer(payload)?.let { m = m.copy(manufacturerId = it.manufacturerId) }
                    AntPages.parseBatteryStatus(payload)?.let { m = m.copy(batteryStatus = it) }
                    val page = AntPages.pageNumber(payload)
                    if (page == AntPages.LEFT_FORCE_ANGLE || page == AntPages.RIGHT_FORCE_ANGLE || page == AntPages.PEDAL_POSITION) {
                        m = m.copy(sendsDynamics = true)
                    }
                    if (found[dn] != m) {
                        found[dn] = m
                        onUpdate(HashMap(found))
                    }
                }
            }
        }

        override fun onChannelDeath() {
            channel = null
        }
    }

    fun stop() {
        stopped = true
        val ch = channel
        channel = null
        scope.launch {
            release(ch)
            runCatching { context.unbindService(conn) }
        }.invokeOnCompletion { scope.cancel() }
    }

    private fun release(ch: AntChannel?) {
        if (ch == null) return
        runCatching { ch.close() }
        runCatching { ch.unassign() }
        runCatching { ch.clearChannelEventHandler() }
        runCatching { ch.release() }
    }
}
