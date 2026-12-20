package com.dangerfield.movingeyes.libraries.ui.debug

import com.dangerfield.movingeyes.libraries.core.logging.KLog
import com.dangerfield.movingeyes.libraries.core.logging.LogEntry
import com.dangerfield.movingeyes.libraries.core.logging.LogId
import com.dangerfield.movingeyes.libraries.core.logging.LogLevel
import com.dangerfield.movingeyes.libraries.core.logging.LogTree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class RecompositionTrackerTest {
    @Test
    fun `one warning per burst even when a burst outlasts the cooldown`() {
        val clock = TestTimeSource()
        val tracker = RecompositionTracker(
            tag = "App",
            logEvery = 1,
            rapidThreshold = 20,
            rapidWindowMillis = 5000,
            rapidCooldownMillis = 5000,
            timeSource = clock,
        )
        val alerts = mutableListOf<Long>()
        val levels = mutableListOf<LogLevel>()
        val tree = object : LogTree() {
            override fun log(entry: LogEntry): LogId? {
                if (entry.tag == "Recompose/App") levels.add(entry.level)
                return null
            }
        }

        fun compose(count: Int) {
            repeat(count) {
                tracker.onRecompose({}) { alerts.add(it.totalCount) }
                clock += 100.milliseconds
            }
        }

        KLog.plant(tree)
        try {
            compose(186)
            assertEquals(listOf(21L), alerts)
            clock += 6.seconds
            compose(20)
            assertEquals(listOf(21L, 206L), alerts)
            assertEquals(206, levels.count { it == LogLevel.Debug })
            assertEquals(listOf(LogLevel.Warn, LogLevel.Warn), levels.filter { it != LogLevel.Debug })
        } finally {
            KLog.uproot(tree)
        }
    }
}
