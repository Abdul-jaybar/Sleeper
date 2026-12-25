package app.sleeper.phone

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.NightSound
import app.sleeper.core.Screen
import app.sleeper.core.Settings
import app.sleeper.core.SoundClip
import app.sleeper.core.WakeSound
import app.sleeper.core.Woke
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/** Nights and settings, as plain files in the app's private storage. */
object Store {
    private lateinit var root: File
    private lateinit var settingsFile: AtomicFile
    private val _nights = MutableStateFlow<List<Night>>(emptyList())
    private val _settings = MutableStateFlow(Settings())
    val nights: StateFlow<List<Night>> = _nights
    val settings: StateFlow<Settings> = _settings
    @Volatile var ready = false; private set

    @Synchronized fun open(context: Context) {
        if (ready) return
        root = File(context.filesDir, "nights").apply { mkdirs() }
        settingsFile = AtomicFile(File(context.filesDir, "settings.json"))
        _settings.value = runCatching { readSettings(JSONObject(String(settingsFile.readFully()))) }.getOrDefault(Settings())
        _nights.value = root.listFiles().orEmpty().mapNotNull { dir ->
            runCatching { readNight(JSONObject(String(AtomicFile(File(dir, "night.json")).readFully()))) }.onFailure { if (File(dir, "night.json").exists()) Log.w("Sleeper", "unreadable night ${dir.name}", it) }.getOrNull()
        }.sortedByDescending { it.start }
        ready = true
    }

    fun change(settings: Settings) { _settings.value = settings; write(settingsFile, json(settings)) }
    fun change(f: (Settings) -> Settings) = change(f(_settings.value))

    fun folder(id: String) = File(root, id).apply { mkdirs() }
    fun file(night: Night, name: String) = File(File(root, night.id), name)

    @Synchronized fun save(night: Night) {
        write(AtomicFile(File(folder(night.id), "night.json")), json(night))
        _nights.value = (_nights.value.filter { it.id != night.id } + night).sortedByDescending { it.start }
    }

    @Synchronized fun delete(night: Night) { File(root, night.id).deleteRecursively(); _nights.value = _nights.value.filter { it.id != night.id } }
    @Synchronized fun deleteAll() { root.listFiles().orEmpty().forEach { it.deleteRecursively() }; _nights.value = emptyList() }
    fun bytes(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    fun freeBytes(): Long = root.usableSpace

    private fun write(file: AtomicFile, o: JSONObject) {
        val out = file.startWrite()
        try { out.write(o.toString().toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); Log.e("Sleeper", "save failed", e) }
    }

    /** Minutes are kept as 0..100 so a whole night is a couple of kilobytes. */
    private fun pack(l: List<Float>) = JSONArray(l.map { (it * 100).roundToInt() })
    private fun JSONObject.floats(k: String) = optJSONArray(k)?.let { a -> List(a.length()) { a.getInt(it) / 100f } }.orEmpty()
    private fun JSONObject.text(k: String) = if (isNull(k)) null else optString(k).ifBlank { null }
    private inline fun <reified E : Enum<E>> JSONObject.pick(k: String, or: E): E = enumValues<E>().firstOrNull { it.name == optString(k) } ?: or

    fun json(n: Night) = JSONObject().apply {
        put("id", n.id); put("start", n.start); put("end", n.end); put("mode", n.mode.name); put("tag", n.tag); put("note", n.note)
        put("movement", pack(n.movement)); put("noise", pack(n.noise)); put("snore", JSONArray(n.snore))
        put("clips", JSONArray(n.clips.map { JSONObject().put("file", it.file).put("at", it.at).put("label", it.label).put("seconds", it.seconds.toDouble()) }))
        put("video", n.video ?: JSONObject.NULL); put("cover", n.cover ?: JSONObject.NULL); put("frames", n.frames); put("snoozes", n.snoozes); put("woke", n.woke.name); put("test", n.test); put("gap", n.gap)
    }

    fun readNight(o: JSONObject) = Night(
        o.getString("id"), o.getLong("start"), o.getLong("end"), o.pick("mode", Mode.Hours), o.optString("tag"), o.optString("note"),
        o.floats("movement"), o.floats("noise"), o.optJSONArray("snore")?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty(),
        o.optJSONArray("clips")?.let { a -> List(a.length()) { a.getJSONObject(it) }.map { SoundClip(it.getString("file"), it.getLong("at"), it.getString("label"), it.getDouble("seconds").toFloat()) } }.orEmpty(),
        o.text("video"), o.text("cover"), o.optInt("frames"), o.optInt("snoozes"), o.pick("woke", Woke.Self), o.optBoolean("test"), o.optString("gap"),
    )

    fun json(s: Settings) = JSONObject().apply {
        put("name", s.name); put("onboarded", s.onboarded); put("goal", s.goal.toDouble()); put("alarmOn", s.alarmOn); put("alarmHour", s.alarmHour); put("alarmMinute", s.alarmMinute)
        put("sunrise", s.sunrise); put("early", s.early); put("snooze", s.snooze); put("sound", s.sound.name); put("volume", s.volume.toDouble()); put("vibrate", s.vibrate); put("mode", s.mode.name)
        put("frontCamera", s.frontCamera); put("zoom", s.zoom.toDouble()); put("listen", s.listen); put("keepClips", s.keepClips); put("screen", s.screen.name); put("red", s.red); put("dim", s.dim.toDouble())
        put("silence", s.silence); put("nightSound", s.nightSound.name); put("nightSoundMinutes", s.nightSoundMinutes); put("haptics", s.haptics); put("tags", JSONArray(s.tags))
    }

    fun readSettings(o: JSONObject): Settings {
        val d = Settings()
        fun f(k: String, or: Float) = o.optDouble(k, or.toDouble()).toFloat()
        return Settings(
            o.optString("name"), o.optBoolean("onboarded"), f("goal", d.goal), o.optBoolean("alarmOn", d.alarmOn), o.optInt("alarmHour", d.alarmHour), o.optInt("alarmMinute", d.alarmMinute),
            o.optInt("sunrise", d.sunrise), o.optInt("early", d.early), o.optInt("snooze", d.snooze), o.pick("sound", d.sound), f("volume", d.volume), o.optBoolean("vibrate", d.vibrate), o.pick("mode", d.mode),
            o.optBoolean("frontCamera", d.frontCamera), f("zoom", d.zoom), o.optBoolean("listen", d.listen), o.optBoolean("keepClips", d.keepClips), o.pick("screen", d.screen), o.optBoolean("red", d.red), f("dim", d.dim),
            o.optBoolean("silence", d.silence), o.pick("nightSound", d.nightSound), o.optInt("nightSoundMinutes", d.nightSoundMinutes), o.optBoolean("haptics", d.haptics),
            o.optJSONArray("tags")?.let { a -> List(a.length()) { a.getString(it) } } ?: d.tags,
        )
    }
}
