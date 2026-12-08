package dev.jw.tvhome.night

/** What the Headphones panel shows, built from what Android reports, with no Android in it. */

/** A bonded Bluetooth device as Android reports it. [audio] is true for a headset, headphones or speaker class. */
data class PairedDevice(val name: String, val audio: Boolean, val connected: Boolean)

/** What the Bluetooth part of the panel can say. */
sealed interface BluetoothView {
    /** BLUETOOTH_CONNECT was not granted, so the paired list cannot be read. */
    data object NoPermission : BluetoothView

    data object Off : BluetoothView

    data object Missing : BluetoothView

    data class Devices(val rows: List<PairedDevice>) : BluetoothView
}

object SoundPanel {
    /** Paired audio devices only (the remote is a bonded device too), connected ones first, then by name. */
    fun audioDevices(bonded: List<PairedDevice>): List<PairedDevice> =
        bonded.filter { it.audio }.sortedWith(compareByDescending<PairedDevice> { it.connected }.thenBy { it.name.lowercase() })

    /** Android's output device types, as far as the panel names them. */
    enum class Output { TV_SPEAKERS, HDMI, BLUETOOTH, WIRED, OTHER }

    /** The first output for media, in the order Android lists them, as a line for the panel. */
    fun whereSoundGoes(outputs: List<Output>, bluetoothName: String?): String = when (outputs.firstOrNull()) {
        null -> "Unknown"
        Output.TV_SPEAKERS -> "TV speakers"
        Output.HDMI -> "HDMI (soundbar or receiver)"
        Output.BLUETOOTH -> "Bluetooth" + if (bluetoothName != null) ": $bluetoothName" else ""
        Output.WIRED -> "Wired headphones"
        Output.OTHER -> "Another output"
    }
}

/** The TV's own AirPlay receiver (TCL's and MediaTek's packages). Read-only: the launcher never changes it. */
data class AirPlayStatus(
    /** A package that provides the receiver is installed and enabled. */
    val providerEnabled: Boolean,
    /** The name the TV gives itself (Settings > device name), which AirPlay advertises. */
    val name: String?,
    /** True: this TV's AirPlay service was seen on the network. False: looked and did not see it. Null: could not look. */
    val onNetwork: Boolean?,
)

object AirPlayText {
    fun headline(s: AirPlayStatus): String = when {
        !s.providerEnabled -> "AirPlay is not available on this TV"
        s.onNetwork == true -> "AirPlay is on" + nameSuffix(s.name)
        s.onNetwork == false -> "AirPlay is installed" + nameSuffix(s.name) + ", but this TV did not see it on the network"
        else -> "AirPlay is installed" + nameSuffix(s.name) + " (could not check the network)"
    }

    private fun nameSuffix(name: String?) = if (name.isNullOrBlank()) "" else ": $name"

    /** The advertised service names that are this TV's: AirPlay names may carry a " (2)" style suffix. */
    fun isThisTv(advertised: String, tvName: String?): Boolean {
        if (tvName.isNullOrBlank()) return false
        val a = advertised.trim().lowercase()
        val t = tvName.trim().lowercase()
        return a == t || a.removeSuffix(")").substringBeforeLast(" (") == t
    }
}
