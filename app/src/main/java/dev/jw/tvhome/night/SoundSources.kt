package dev.jw.tvhome.night

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Reads for the Headphones & AirPlay panel. Nothing here changes a setting, a pairing or a connection. */
object SoundSources {
    /** The packages that provide this TV's AirPlay receiver (TCL's launch service and MediaTek's daemon). */
    val AIRPLAY_PACKAGES = listOf("com.tcl.airplay2", "com.mediatek.airplaydaemon")

    /**
     * Paired devices and which are connected. Connection state comes from the A2DP and headset profile proxies:
     * `BluetoothManager.getConnectedDevices` accepts only GATT profiles and throws for A2DP (crashed the panel
     * on the TV, 2026-12-08).
     */
    suspend fun bluetooth(context: Context): BluetoothView {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return BluetoothView.NoPermission
        }
        val manager = context.getSystemService(BluetoothManager::class.java)
        val adapter = manager?.adapter ?: return BluetoothView.Missing
        if (!adapter.isEnabled) return BluetoothView.Off
        return try {
            val connected = connectedAddresses(context, adapter, BluetoothProfile.A2DP) +
                connectedAddresses(context, adapter, BluetoothProfile.HEADSET)
            BluetoothView.Devices(
                adapter.bondedDevices.orEmpty().map {
                    val major = it.bluetoothClass?.majorDeviceClass
                    PairedDevice(
                        name = it.alias ?: it.name ?: "Unnamed device",
                        audio = major == BluetoothClass.Device.Major.AUDIO_VIDEO,
                        connected = it.address in connected,
                    )
                },
            )
        } catch (_: SecurityException) {
            BluetoothView.NoPermission // revoked between the check and the read
        }
    }

    /** Addresses connected on [profile], or none if the TV does not offer that profile or does not answer in time. */
    private suspend fun connectedAddresses(context: Context, adapter: BluetoothAdapter, profile: Int): Set<String> {
        val proxy = CompletableDeferred<BluetoothProfile>()
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(p: Int, service: BluetoothProfile) { proxy.complete(service) }
            override fun onServiceDisconnected(p: Int) = Unit
        }
        if (!adapter.getProfileProxy(context, listener, profile)) return emptySet()
        val service = withTimeoutOrNull(PROFILE_WAIT_MS) { proxy.await() } ?: return emptySet()
        return try {
            service.connectedDevices.map { it.address }.toSet()
        } finally {
            adapter.closeProfileProxy(profile, service)
        }
    }

    /** Where media sound goes right now, and the name of the Bluetooth device when it is one. */
    fun route(context: Context): String {
        val audio = context.getSystemService(AudioManager::class.java) ?: return "Unknown"
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
        val devices: List<AudioDeviceInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            audio.getAudioDevicesForAttributes(attributes)
        } else {
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }
        val outputs = devices.map {
            when (it.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> SoundPanel.Output.TV_SPEAKERS
                AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> SoundPanel.Output.HDMI
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID -> SoundPanel.Output.BLUETOOTH
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> SoundPanel.Output.WIRED
                else -> SoundPanel.Output.OTHER
            }
        }
        val name = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
            ?.productName?.toString()?.takeIf { it.isNotBlank() }
        return SoundPanel.whereSoundGoes(outputs, name)
    }

    /**
     * The TV's Bluetooth settings (the place to connect or disconnect on this TV), or null if it has none.
     * Google TV has no ACTION_BLUETOOTH_SETTINGS page; its "Remotes & Accessories" page answers [TV_ACCESSORIES].
     */
    fun bluetoothSettingsIntent(context: Context): android.content.Intent? =
        listOf(Settings.ACTION_BLUETOOTH_SETTINGS, TV_ACCESSORIES)
            .map { android.content.Intent(it).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
            .firstOrNull { it.resolveActivity(context.packageManager) != null }

    const val TV_ACCESSORIES = "com.android.tv.settings.ACCESSORIES_CONNECTED_DEVICES"

    /** The AirPlay receiver: is a provider installed and on, what is the TV called, and was it seen on the network. */
    suspend fun airPlay(context: Context): AirPlayStatus {
        val pm = context.packageManager
        val enabled = AIRPLAY_PACKAGES.any { pkg ->
            runCatching { pm.getApplicationInfo(pkg, 0).enabled }.getOrDefault(false)
        }
        val name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
        val seen = if (enabled) onNetwork(context, name) else null
        return AirPlayStatus(enabled, name, seen)
    }

    /** Looks for `_airplay._tcp` for about 3 seconds and checks only whether this TV's own name is advertised. */
    private suspend fun onNetwork(context: Context, tvName: String?): Boolean? {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return null
        val found = CompletableDeferred<Boolean>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (AirPlayText.isThisTv(service.serviceName, tvName)) found.complete(true)
            }
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { found.completeExceptionally(IllegalStateException("nsd $errorCode")) }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        return try {
            nsd.discoverServices("_airplay._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
            try {
                withTimeoutOrNull(NSD_WAIT_MS) { found.await() } ?: false
            } finally {
                runCatching { nsd.stopServiceDiscovery(listener) }
            }
        } catch (_: Exception) {
            null // could not look; the panel says so rather than guessing
        }
    }

    private const val NSD_WAIT_MS = 3_000L
    private const val PROFILE_WAIT_MS = 2_000L
}
