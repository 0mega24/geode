package dev.omega24.geode.together

import java.time.Duration

/**
 * How long to wait: between two lines, at most after failures, for a sign of life, between two questions to Mojang,
 * between two reports of one goal, and between two looks at what there is to say: one tick, so what is seen together goes
 * together. Mojang takes about 6 joins in 30 seconds from one player, and joining Hypixel needs them too. A test waits less.
 */
class Waits(
    val between: Duration = Duration.ofSeconds(1),
    val longest: Duration = Duration.ofMinutes(1),
    val silence: Duration = Duration.ofSeconds(50),
    val signIn: Duration = Duration.ofMinutes(1),
    val goals: Duration = Duration.ofSeconds(5),
    val tick: Duration = Duration.ofMillis(50),
)
