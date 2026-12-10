/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package maestro.plugins.firetv.shared

import maestro.plugins.sdk.media.PlaybackState
import maestro.utils.MaestroTimer
import org.slf4j.LoggerFactory
import java.util.Locale

/**
 * Holds a playback state for a duration and grades the reads; shared by assertVideoPlaybackState and
 * assertAudioPlaybackState, which pass in their own state read.
 */
internal object PlaybackStateGrader {

    private val logger = LoggerFactory.getLogger(this::class.java)

    private const val MAX_CONSECUTIVE_UNREADABLE_READS = 3

    /** One reading of the state, taken once per poll; a null state matches no expected state. */
    private data class Sample(val atMs: Long, val state: PlaybackState?)

    /**
     * Holds [expect] for [holdSec], reading the state with [readState] about every [pollIntervalSec],
     * then grades the reads. [command] prefixes the log lines and [medium] (video, audio) names the
     * state in the failure. Returns why the state didn't hold, or null when it did.
     */
    fun holdAndGrade(
        command: String,
        medium: String,
        appId: String,
        expect: PlaybackState,
        holdSec: Int,
        pollIntervalSec: Int,
        maxBufferingTimeSec: Int?,
        readState: () -> PlaybackState?,
    ): String? {
        val intervalMs = pollIntervalSec * 1000L

        // Hold the state for the duration. An unreadable read (the read failed or, for paused and
        // stopped, the state is unknown) is skipped; MAX_CONSECUTIVE_UNREADABLE_READS in a row end the
        // hold. For playing, unknown and failed reads are kept and count toward maxBufferingTime.
        var unreadable = 0
        val samples = mutableListOf(Sample(System.currentTimeMillis(), expect))
        val windowEnd = System.currentTimeMillis() + holdSec * 1000L
        while (System.currentTimeMillis() < windowEnd) {
            val pause = minOf(intervalMs, windowEnd - System.currentTimeMillis())
            if (pause > 0) MaestroTimer.sleep(MaestroTimer.Reason.BUFFER, pause)
            val at = System.currentTimeMillis()
            var readError: String? = null
            val state = try {
                readState()
            } catch (e: Exception) {
                readError = "read failed: ${e.message}"
                null
            }
            if (readError == null && (state != null || expect == PlaybackState.PLAYING)) {
                samples += Sample(at, state)
                unreadable = 0
                continue
            }
            // For playing, a failed read is an unknown state too, so it counts toward maxBufferingTime.
            if (expect == PlaybackState.PLAYING) samples += Sample(at, null)
            val reason = readError ?: "state unknown"
            logger.warn(
                "[$command] $appId, holding ${expect.name.lowercase()}: unreadable $medium read " +
                    "${++unreadable}/$MAX_CONSECUTIVE_UNREADABLE_READS in a row ($reason)"
            )
            if (unreadable >= MAX_CONSECUTIVE_UNREADABLE_READS) {
                return "$medium state unreadable for $MAX_CONSECUTIVE_UNREADABLE_READS reads in a row (last: $reason)"
            }
        }

        // Grade. Playing tolerates short disruptions (rebuffering, ad-to-content switches); paused
        // and stopped must hold throughout. maxBufferingTime is set for playing only (evaluateScripts).
        return grade(samples, expect, (maxBufferingTimeSec ?: 0) * 1000L, windowEnd, medium)
    }

    /**
     * Returns why [samples] don't show [expect] holding, or null when they do. [samples] starts with
     * the wait's matching read. Fails when no later read matches, or when the longest run of
     * non-matching reads lasts longer than [allowedGapMs] (0 = any non-matching read fails). A run
     * lasts from its first read to the next matching read, or to [windowEndMs] if the state never
     * comes back, on the reads' real timestamps (a Fire OS read takes seconds, not pollInterval).
     */
    private fun grade(samples: List<Sample>, expect: PlaybackState, allowedGapMs: Long, windowEndMs: Long, medium: String): String? {
        val expected = expect.name.lowercase()
        if (samples.drop(1).none { it.state == expect }) {
            return "no read during the hold was $expected"
        }

        var runStart: Sample? = null
        var longestGapMs = 0L
        var worst: Sample? = null
        // The end of the hold closes a run that is still open after the last read.
        for (s in samples + Sample(maxOf(windowEndMs, samples.last().atMs), expect)) {
            if (s.state != expect) {
                if (runStart == null) runStart = s
                continue
            }
            val start = runStart ?: continue
            val gapMs = s.atMs - start.atMs
            if (worst == null || gapMs > longestGapMs) {
                longestGapMs = gapMs
                worst = start
            }
            runStart = null
        }
        if (worst == null || (allowedGapMs > 0 && longestGapMs <= allowedGapMs)) return null
        val limit = if (expect == PlaybackState.PLAYING) " (maxBufferingTime ${allowedGapMs / 1000} s)" else ""
        val gapSec = String.format(Locale.ROOT, "%.1f", longestGapMs / 1000.0)
        return "$medium was ${worst.state?.name?.lowercase() ?: "unknown"}, not $expected, for $gapSec s$limit"
    }
}
