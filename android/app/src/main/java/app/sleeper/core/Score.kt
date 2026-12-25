package app.sleeper.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** The same simple, explainable score as the iPhone app. Not a medical measure. */
data class Score(val length: Int, val calm: Int, val quiet: Int, val steady: Int) {
    val total: Int get() = length + calm + quiet + steady

    companion object {
        const val LENGTH = 50
        const val CALM = 25
        const val QUIET = 15
        const val STEADY = 10

        fun of(night: Night, goal: Float, before: List<Night>): Score {
            val length = (min(1f, night.hours / max(goal, 1f)).pow(1.4f) * LENGTH).roundToInt()

            val restless = if (night.movement.isEmpty()) 0.1f else night.movement.average().toFloat()
            val calm = ((1 - min(1f, restless * 2.5f)) * CALM).roundToInt()

            val minutes = max(1, max(night.movement.size, night.noise.size))
            val snoreShare = night.snore.size / minutes.toFloat()
            val jolts = min(0.5f, night.noise.jolts() * 0.04f)
            val quiet = (max(0f, 1 - snoreShare * 2.5f - jolts) * QUIET).roundToInt()

            val recent = before.filter { it.id != night.id && !it.test && it.start < night.start }
                .sortedByDescending { it.start }.take(7)
            val steady = if (recent.isEmpty()) 7 else {
                val usual = recent.map { it.start.bedMinute() }.average()
                (max(0.0, 1 - abs(night.start.bedMinute() - usual) / 120) * STEADY).roundToInt()
            }
            return Score(length, calm, quiet, steady)
        }
    }
}

/** Minutes after noon, so bedtimes either side of midnight sit next to each other. */
fun Long.bedMinute(): Int = local().let { (it.hour * 60 + it.minute + 720) % 1440 }

/** Sudden loud minutes after a quiet one. */
fun List<Float>.jolts(): Int = zipWithNext().count { (a, b) -> b > 0.55f && a < 0.25f }

enum class Phase { Still, Light, Restless }

fun Night.phases(): List<Phase> = List(max(movement.size, noise.size)) { i ->
    val level = max(movement.getOrElse(i) { 0f }, noise.getOrElse(i) { 0f } * 0.6f)
    when {
        level < 0.08f -> Phase.Still
        level < 0.30f -> Phase.Light
        else -> Phase.Restless
    }
}

/** One line on the night, in Sleeper's voice. */
fun verdict(hours: Float, goal: Float): String = when {
    hours < 1f -> "That was a nap."
    hours < 4f -> "Survival mode."
    hours < 5.5f -> "Coffee will be involved."
    hours < goal - 0.75f -> "Close. Not quite."
    hours < goal + 0.25f -> "A proper night."
    hours < 9.5f -> "Fully charged."
    else -> "Did you hibernate?"
}
