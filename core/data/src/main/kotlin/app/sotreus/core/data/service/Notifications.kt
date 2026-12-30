package app.sotreus.core.data.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import app.sotreus.core.data.R

object Notifications {
    const val CHANNEL_OBSERVATION = "observation"
    const val CHANNEL_PRESENCE = "presence"
    /** New mesh messages (HANDOFF_V3_MESH.md §1). Default importance; content hidden on the lock screen. */
    const val CHANNEL_MESH = "mesh_messages"
    /** A received SOS (HANDOFF_V3_MESH.md §6): its own channel, high importance, so it is heard over ordinary messages. */
    const val CHANNEL_SOS = "mesh_sos"
    const val ID_SESSION = 1001
    const val ID_PRESENCE = 1002
    const val ID_EDGE = 1003
    /** Mesh message notifications use this base plus the conversation's hash. */
    const val ID_MESH_BASE = 2000
    /** One SOS notification per sender, clear of the message range above. */
    const val ID_SOS_BASE = 0x20000

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_OBSERVATION, context.getString(R.string.data_channel_observation), NotificationManager.IMPORTANCE_LOW)
                .apply { description = context.getString(R.string.data_channel_observation_description) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PRESENCE, context.getString(R.string.data_channel_presence), NotificationManager.IMPORTANCE_LOW)
                .apply { description = context.getString(R.string.data_channel_presence_description) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MESH, context.getString(R.string.data_channel_mesh), NotificationManager.IMPORTANCE_DEFAULT)
                .apply {
                    description = context.getString(R.string.data_channel_mesh_description)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SOS, context.getString(R.string.data_channel_sos), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = context.getString(R.string.data_channel_sos_description)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                    enableVibration(true)
                    vibrationPattern = SOS_VIBRATION
                },
        )
    }

    /** Three long pulses, unlike an ordinary message. */
    private val SOS_VIBRATION = longArrayOf(0, 600, 250, 600, 250, 600)

    /** The launcher activity, so notification taps open the app without a compile-time dependency. */
    fun launchIntent(context: Context) = context.packageManager.getLaunchIntentForPackage(context.packageName)
}
