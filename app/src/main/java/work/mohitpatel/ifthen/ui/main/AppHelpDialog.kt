package work.mohitpatel.ifthen.ui.main

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import work.mohitpatel.ifthen.databinding.DialogAppHelpBinding
import work.mohitpatel.ifthen.databinding.ItemHelpSectionBinding
import work.mohitpatel.ifthen.ui.privacy.PrivacyNoticeActivity

data class HelpSection(val title: String, val body: String)

object AppHelpDialog {

    fun show(context: Context) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogAppHelpBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        val sections = listOf(
            HelpSection(
                "1. What If-Then Does & Event-Driven Engine",
                "If-Then automates your Android phone using IF → THEN rules with minimal background footprint.\n• Event-driven rules (SMS, Calls, Boot, SIM Swap, NFC Tag, Alarms, Wi-Fi, Bluetooth) keep 0 app foreground services running while idle.\n• Continuous sensors (Shake, Proximity, Light, Flip, Screen, Geofence) start EngineForegroundService only when enabled.\n• Quick Settings Tile & Home-Screen Rule Widgets let you control rules or run THEN actions in 1 tap without a persistent foreground service."
            ),
            HelpSection(
                "2. IF Conditions + AND / OR Logic + Pickers",
                "Listen to 28 Android APIs: SMS, Calls, Notifications (posted/dismissed), Battery %, Charging, Screen/Lock, Headset, USB, DND, Boot, SIM State & SIM Swap, NFC Tag Tap, Persistent Variable, Wi-Fi/Network, Bluetooth, Airplane Mode, Sensors, Geofence (with 1-tap Current GPS), Time Schedule/Window, Date / Weekday / Month, App Opened, and Custom Broadcasts.\n• Combine conditions with AND / OR, use the App Chooser instead of typing package names, and tap 'i' on any API to see how Android calls it."
            ),
            HelpSection(
                "3. Wildcards (*, ?) & Diagnostic Variables",
                "• In IF filters: * matches any text, ? matches 1 character (e.g. *LOST* or FIND ?). Captured * segments become {capture_1}, {capture_2}.\n• In THEN actions: {sender}, {sender_name}, {message}, {lat}, {lng}, {accuracy}, {maps_link}, {location_source}, {cell_towers}, {tower_count}, {battery}, {charging}, {wifi_ssid}, {storage_free}, {uptime}, {device_model}, {time}, {network}, {loop_index}, {loop_count}, and persistent {var:name}."
            ),
            HelpSection(
                "4. THEN Actions, OR Fallbacks, Loops & Variables",
                "Chain 30 Android actions: Fetch Location, Flashlight/Strobe/SOS, Lock Screen, Max Volumes + Clear DND, Anti-Silence Alarm Siren, Play Music as Alarm (pick any song/ringtone), Lost-Device Lock Screen, Send SMS, Post Notification, Speak TTS, Reject Call, Ringer/DND, Vibrate, Brightness, Screen Timeout, Auto-Rotate, Quick Settings Panels, Wake Screen, Media Controls, Clipboard, Open App/URL, HTTP Webhook, Broadcast Intent, Secure System Toggle, Set Persistent Variable, Delay.\n• AND runs alongside the previous step; OR runs only if the previous step failed.\n• FOR Loop (or Repeat Times 1–100) sets how many times actions run, and Set Variable lets rules share persistent flags (like lost_mode)."
            ),
            HelpSection(
                "5. Lost-Device Recovery, 3-Tower Fallback & SIM Swap",
                "Use '+ Lost SMS Preset' on the home screen for instant recovery:\n1. Fetch Location tries GPS/Network first.\n2. If GPS fails indoors, it scans visible towers (inheriting serving MCC/MNC onto neighbor cells) and resolves coordinates via UnwiredLabs Multi-Cell API or your local self-learning cell_towers cache.\n3. Opt in to Passive Cell Learning in Permissions Hub (0 extra GPS drain) to map towers along your daily routes.\n4. Add a SIM Card Swapped rule to alert trusted contacts if a thief swaps your SIM."
            ),
            HelpSection(
                "6. Trigger Password, Stop Popup & App Password",
                "Tap the Lock icon (or 'Set Trigger PW' pill) to configure:\n• Incoming Trigger Password: Required inside incoming SMS, notifications, and broadcasts (e.g. LOST \"password\"). Encrypted via Android Keystore and shown masked with eye toggle.\n• App Lock Password & Biometric: Protects opening If Then and silencing alerts (with confirmation warning before removal).\n• Running Rule Stop Popup: When any rule runs, tap the 'Rule <name> is working' notification to open the Stop Popup — enter your password (or type STOP if no password is set) to stop alerts and pause that rule."
            ),
            HelpSection(
                "7. Home-Screen Widgets, Permissions & Termux ADB",
                "• Pin button (on any rule card) or your launcher's Widgets drawer lets you pin a 1-tap Home-Screen Shortcut to run that rule anytime.\n• Shield icon (Permissions Hub): Grant SMS, Background Location, Device Admin, Notification Listener, Accessibility, DND Policy, Modify System Settings, Unrestricted Battery, and Full-Screen Lost Alert.\n• Same-Device Termux ADB Guide: Built-in 7-step guide inside Permissions Hub to grant WRITE_SECURE_SETTINGS without PC or root.\n• Backup icon: Export or import all rules as JSON."
            ),
            HelpSection(
                "8. Zero-Server Privacy & No Bundled Token",
                "• If Then has NO developer server and stores NO user data remotely. Rules, passwords, variables, logs, and learned cell towers stay on your phone.\n• No developer API token is bundled in the app; 3-Tower cell lookup runs offline from your local SQLite cache/CSV unless you enter your own UnwiredLabs token in Permissions Hub.\n• Tap 'Privacy Warning' above to view the full disclosure page."
            )
        )

        binding.helpRecyclerView.layoutManager = LinearLayoutManager(context)
        binding.helpRecyclerView.adapter = HelpAdapter(sections)
        binding.btnOpenPrivacyNotice.setOnClickListener {
            dialog.dismiss()
            context.startActivity(PrivacyNoticeActivity.createIntent(context, requireAck = false))
        }
        binding.btnCloseHelp.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private class HelpAdapter(private val items: List<HelpSection>) :
        RecyclerView.Adapter<HelpAdapter.VH>() {

        class VH(val binding: ItemHelpSectionBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            return VH(ItemHelpSectionBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.binding.tvHelpTitle.text = item.title
            holder.binding.tvHelpBody.text = item.body
        }

        override fun getItemCount(): Int = items.size
    }
}
