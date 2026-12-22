package dev.nekodl

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.channels.Channel

/** Room owns queue order. A single main-thread dispatcher owns all state transitions. */
class DownloadService : Service() {
    private val store get() = (application as NekoApp).store
    private val running = mutableSetOf<String>()
    private val attempts = mutableMapOf<String, Int>()
    private var scheduler: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var latest = 0
    private val channel = "transfers"
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latest = startId
        if (scheduler?.isActive == true) wake.trySend(Unit)
        notifications.createNotificationChannel(NotificationChannel(channel, getString(R.string.channel),
            NotificationManager.IMPORTANCE_LOW))
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (scheduler?.isActive != true) scheduler = store.scope.launch {
            store.ready.await()
            while (isActive) {
                val version = latest
                val queue = store.db.next()
                if (queue.isEmpty() && running.isEmpty() && version == latest) {
                    stopSelfResult(version)
                    break
                }
                if (store.canRun()) for (entry in queue) {
                    if (running.size >= store.options.value.parallel) break
                    if (entry.id in running || store.commands.containsKey(entry.id)) continue
                    if (store.db.move(entry.id, State.QUEUED, State.ACTIVE) != 1) continue
                    running.add(entry.id)
                    store.scope.launch { work(entry) }
                }
                if (android.os.Build.VERSION.SDK_INT < 33 || checkSelfPermission(
                        android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                ) notifications.notify(1, notification())
                withTimeoutOrNull(1000L) { wake.receive() }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun work(entry: Item) {
        val id = entry.id
        try {
            val result = withContext(Dispatchers.IO) { TransferJob(store, entry).execute() }
            val command = store.commands.remove(id)
            val paused = result.copy(state = State.PAUSED, problem = null,
                bytes = store.live.value[id]?.transfer?.bytes ?: 0)
            when {
                result.state == State.DONE -> store.db.update(result)
                command == Command.CANCEL -> store.discard(entry)
                command == Command.PAUSE -> store.db.update(paused)
                !store.canRun() || result.problem == Problem.INTERRUPTED ->
                    store.db.update(result.copy(state = State.QUEUED, problem = null))
                result.problem == Problem.NETWORK && (attempts[id] ?: 0) < 2 -> {
                    val attempt = (attempts[id] ?: 0) + 1
                    attempts[id] = attempt
                    delay(1500L * attempt)
                    when (store.commands.remove(id)) {
                        Command.CANCEL -> store.discard(entry)
                        Command.PAUSE -> store.db.update(paused)
                        else -> store.db.update(result.copy(state = State.QUEUED, problem = null))
                    }
                }
                else -> store.db.update(result)
            }
        } finally {
            store.live.update { it - id }
            running.remove(id)
            wake.trySend(Unit)
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val fraction = store.live.value.values.firstOrNull()?.transfer?.fraction
        val text = when {
            store.online.value == Network.OFFLINE -> getString(R.string.offline)
            !store.canRun() -> getString(R.string.wait_wifi)
            running.isEmpty() -> getString(R.string.queued)
            else -> resources.getQuantityString(R.plurals.active_count, running.size, running.size)
        }
        return Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.notification)
            .setContentTitle(getString(R.string.app_name)).setContentText(text)
            .setProgress(100, ((fraction ?: 0f) * 100).toInt(), fraction == null || running.size != 1)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        running.forEach { store.commands[it] = Command.PAUSE }
        stopSelf()
    }

    override fun onDestroy() {
        scheduler?.cancel()
        running.forEach { store.commands[it] = Command.PAUSE }
        super.onDestroy()
    }
}
