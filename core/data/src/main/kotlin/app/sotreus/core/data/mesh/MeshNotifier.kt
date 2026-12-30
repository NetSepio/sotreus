package app.sotreus.core.data.mesh

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.sotreus.core.data.R
import app.sotreus.core.data.service.Notifications
import app.sotreus.core.database.entity.MeshMessageEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts a notification for a new mesh message (HANDOFF_V3_MESH.md §1): the sender and the text,
 * one notification per conversation, content hidden on the lock screen. Nothing when the owner
 * has not allowed notifications.
 */
@Singleton
class MeshNotifier @Inject constructor(@ApplicationContext private val context: Context) {
    /** [channelName] is set for a channel message: the title then reads "sender · channel". */
    fun message(m: MeshMessageEntity, senderName: String?, channelName: String?) {
        if (!allowed()) return
        val sender = senderName ?: app.sotreus.edge.protocol.mesh.MeshNodeId.format(m.fromNode)
        val title = channelName?.let { context.getString(R.string.data_notification_mesh_channel, sender, it) } ?: sender
        val public = NotificationCompat.Builder(context, Notifications.CHANNEL_MESH)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(context.getString(R.string.data_notification_mesh_public))
            .build()
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_MESH)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(m.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setAutoCancel(true)
            .setContentIntent(tap())
            .build()
        post(Notifications.ID_MESH_BASE + (m.conversation.hashCode() and 0xFFFF), n)
    }

    /**
     * A received SOS: heard over ordinary messages, and again each time the sender repeats it. The
     * lock screen says there is one, without the text or its coordinates.
     */
    fun sos(m: MeshMessageEntity, senderName: String?, channelName: String?, untimed: Boolean) {
        if (!allowed()) return
        val sender = senderName ?: app.sotreus.edge.protocol.mesh.MeshNodeId.format(m.fromNode)
        val public = NotificationCompat.Builder(context, Notifications.CHANNEL_SOS)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(context.getString(R.string.data_notification_sos_public))
            .build()
        val n = sosBuilder(m, context.getString(R.string.data_notification_sos, sender))
            .setSubText(if (untimed) context.getString(R.string.data_notification_sos_untimed) else channelName)
            .setWhen(m.atMs).setShowWhen(!untimed)
            .setPublicVersion(public)
            .build()
        post(sosId(m.fromNode), n)
    }

    /** The sender said they are safe: their SOS notification says so, quietly. Nothing when it is no longer there. */
    fun sosEnded(m: MeshMessageEntity, senderName: String?) {
        if (!sosShown(m.fromNode)) return
        if (!allowed()) return
        val sender = senderName ?: app.sotreus.edge.protocol.mesh.MeshNodeId.format(m.fromNode)
        post(sosId(m.fromNode), sosBuilder(m, context.getString(R.string.data_notification_sos_ended, sender)).setOnlyAlertOnce(true).build())
    }

    /** An SOS from this node is in the notification list. */
    fun sosShown(from: Long): Boolean = runCatching { NotificationManagerCompat.from(context).activeNotifications.any { it.id == sosId(from) } }.getOrDefault(false)

    private fun sosBuilder(m: MeshMessageEntity, title: String) = NotificationCompat.Builder(context, Notifications.CHANNEL_SOS)
        .setSmallIcon(android.R.drawable.stat_sys_warning)
        .setContentTitle(title)
        .setContentText(m.text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
        .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setAutoCancel(true)
        .setContentIntent(tap())

    private fun sosId(from: Long) = Notifications.ID_SOS_BASE + (from.hashCode() and 0xFFFF)

    private fun tap(): PendingIntent? = Notifications.launchIntent(context)?.let {
        PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun allowed(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Posts it, unless the owner has not allowed notifications. */
    private fun post(id: Int, n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        Notifications.ensureChannels(context)
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}
