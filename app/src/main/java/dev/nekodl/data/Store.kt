package dev.nekodl

import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.*
import androidx.core.content.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class State { QUEUED, ACTIVE, PAUSED, FAILED, DONE }
enum class Command { CANCEL, PAUSE }
enum class Stage { LOOKUP, TRANSFER, VIDEO, AUDIO, COMBINE, ENCODE, SAVE }
data class Live(val stage: Stage = Stage.LOOKUP, val transfer: Transfer = Transfer())

@Entity(tableName = "downloads")
data class Item(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val url: String, val title: String, val platform: String, val quality: Quality,
    val created: Long = System.currentTimeMillis(), val cover: String = "", val author: String = "",
    val state: State = State.QUEUED, val problem: Problem? = null,
    val uri: String = "", val mime: String = "", val folder: String = "",
    val bytes: Long = 0, val seconds: Long = 0, val completed: Long = 0,
    val template: Template = Template.TITLE, val publicDownloads: Boolean = false
)

@Dao
interface History {
    @Query("SELECT * FROM downloads ORDER BY created, rowid")
    fun watch(): Flow<List<Item>>
    @Query("SELECT * FROM downloads WHERE state='QUEUED' ORDER BY created, rowid LIMIT 3")
    suspend fun next(): List<Item>
    @Insert suspend fun add(rows: List<Item>)
    @Update suspend fun update(item: Item)
    // An offline post first becomes an album when the service sees the public metadata.
    @Transaction
    suspend fun expand(first: Item, rest: List<Item>) {
        update(first)
        add(rest)
    }
    @Delete suspend fun remove(item: Item)
    @Query("DELETE FROM downloads WHERE state='DONE'") suspend fun clear()
    @Query("UPDATE downloads SET state='PAUSED', problem='INTERRUPTED' WHERE state='ACTIVE'")
    suspend fun recover()
    @Query("UPDATE downloads SET state=:next, problem=NULL WHERE id=:id AND state=:from")
    suspend fun move(id: String, from: State, next: State): Int
}

@Database(entities = [Item::class], version = 1)
abstract class Library : RoomDatabase() { abstract fun history(): History }

class NekoApp : Application() {
    val store by lazy { Store(this) }
}

class Store(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val db = Room.databaseBuilder(app, Library::class.java, "library.db").build().history()
    val inspector = Inspector(app)
    val rows = db.watch().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val live = MutableStateFlow<Map<String, Live>>(emptyMap())
    val planned = ConcurrentHashMap<String, Preview>()
    val commands = ConcurrentHashMap<String, Command>()
    val online = MutableStateFlow(app.network())
    private val prefs = app.getSharedPreferences("options", 0)
    val options = MutableStateFlow(Options(
        quality = Quality.entries[prefs.getInt("quality", 0)],
        theme = ThemeMode.entries[prefs.getInt("theme", 0)],
        dynamic = prefs.getBoolean("colors", true),
        wifi = prefs.getBoolean("wifi", false),
        clipboard = prefs.getBoolean("clip", false),
        haptics = prefs.getBoolean("haptics", false),
        template = Template.entries[prefs.getInt("template", 0)],
        folder = prefs.getString("folder", null) ?: "NekoDL",
        downloads = prefs.getBoolean("downloads", false),
        parallel = prefs.getInt("parallel", 2)
    ))
    val ready = scope.async { db.recover() }

    init {
        app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: android.net.Network) { online.value = app.network() }
                override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) {
                    online.value = app.network()
                }
            }
        )
    }

    fun change(value: Options) {
        options.value = value
        prefs.edit {
            putInt("quality", value.quality.ordinal).putInt("theme", value.theme.ordinal)
                .putBoolean("colors", value.dynamic).putBoolean("wifi", value.wifi)
                .putBoolean("haptics", value.haptics)
                .putBoolean("clip", value.clipboard).putInt("template", value.template.ordinal)
                .putString("folder", value.folder).putBoolean("downloads", value.downloads)
                .putInt("parallel", value.parallel)
        }
    }

    fun canRun() = online.value != Network.OFFLINE && (!options.value.wifi || online.value == Network.WIFI)
    fun start() {
        try {
            app.startForegroundService(Intent(app, DownloadService::class.java))
        } catch (_: IllegalStateException) {
            scope.launch {
                rows.value.filter { it.state == State.QUEUED }.forEach {
                    db.move(it.id, State.QUEUED, State.PAUSED)
                }
            }
        }
    }

    fun resume(item: Item) = scope.launch {
        if (item.state == State.PAUSED || item.state == State.FAILED) {
            commands.remove(item.id)
            if (db.move(item.id, item.state, State.QUEUED) == 1) start()
        }
    }

    fun interrupt(item: Item, cancel: Boolean) = scope.launch {
        commands[item.id] = if (cancel) Command.CANCEL else Command.PAUSE
        if (item.state != State.ACTIVE && db.move(item.id, item.state, State.PAUSED) == 1) {
            commands.remove(item.id)
            if (cancel) discard(item)
        }
    }

    suspend fun discard(item: Item) {
        planned.remove(item.id)
        withContext(Dispatchers.IO) { TransferJob.clean(app, item.id) }
        db.remove(item)
    }
}
