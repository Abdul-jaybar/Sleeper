package app.sleeper.core

enum class WakeSound(val title: String, val line: String) {
    FirstLight("First light", "Soft bells, slowly closer"),
    Harbour("Harbour", "Low chords over water"),
    Birds("Birds", "A garden waking up"),
    Klaxon("Klaxon", "For people who sleep through the others"),
}

enum class NightSound(val title: String) { Off("Off"), Brown("Brown noise"), Rain("Rain"), Ocean("Ocean") }

/** What the screen does once you are asleep. */
enum class Screen(val title: String, val line: String) {
    Clock("Bedside clock", "A dim clock all night. Best on a charger."),
    Off("Screen off", "Goes fully dark. Uses the least battery."),
}

data class Settings(
    val name: String = "",
    val onboarded: Boolean = false,
    val goal: Float = 8f,
    val alarmOn: Boolean = true,
    val alarmHour: Int = 7,
    val alarmMinute: Int = 0,
    /** Minutes of dawn before the alarm. 0 turns it off. */
    val sunrise: Int = 20,
    /** Ring up to this many minutes early if you are already stirring. 0 turns it off. */
    val early: Int = 0,
    val snooze: Int = 9,
    val sound: WakeSound = WakeSound.FirstLight,
    val volume: Float = 0.8f,
    val vibrate: Boolean = true,
    val mode: Mode = Mode.Film,
    val frontCamera: Boolean = true,
    val zoom: Float = 1f,
    val listen: Boolean = true,
    val keepClips: Boolean = true,
    val screen: Screen = Screen.Clock,
    /** Red digits keep your eyes used to the dark. */
    val red: Boolean = true,
    val dim: Float = 0.25f,
    val silence: Boolean = false,
    val nightSound: NightSound = NightSound.Off,
    val nightSoundMinutes: Int = 30,
    val haptics: Boolean = true,
    val tags: List<String> = listOf("School night", "Weekend", "Nap"),
)
