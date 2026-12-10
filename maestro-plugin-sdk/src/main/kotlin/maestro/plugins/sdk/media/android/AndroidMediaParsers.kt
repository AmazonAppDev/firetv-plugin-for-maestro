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

package maestro.plugins.sdk.media.android

import maestro.plugins.sdk.media.PlaybackState

/**
 * Pure parsers and the video and audio state rules for the Android/Fire OS media reads. Every
 * source is an Android framework service (MediaSessionService, ResourceManagerService,
 * AudioService), so the same patterns hold on every SoC.
 */
internal object AndroidMediaParsers {

    /** Android `PlaybackState` constants. */
    private const val STATE_PAUSED = 2
    private const val STATE_PLAYING = 3
    private const val STATE_BUFFERING = 6

    /**
     * Matches both formats of the session state line:
     *   Fire OS 7/8:   state=PlaybackState {state=3, position=...}
     *   Fire OS 14/16: state=PlaybackState {state=PLAYING(3), position=...}
     */
    private val SESSION_STATE = Regex("""state=PlaybackState\s*\{state=(?:[A-Z_]+\()?(-?\d+)""")
    private val SESSION_PACKAGE = Regex("""^\s*package=(\S+)""")

    private val PM_UID = Regex("""\buid:(\d+)""")

    private val RM_PID = Regex("""^\s*Pid:\s*(\d+)""")
    private val RM_NAME = Regex("""^\s*Name:\s*(.*)$""")
    /** A video codec resource: `secure-codec/video-codec:[]:1` (Android 12+) or `non-secure-codec/video-codec:1` (Android 9). */
    private val RM_VIDEO_CODEC = Regex("""^\s*(?:non-)?secure-codec/video-codec\b""")

    /**
     * `AudioPlaybackConfiguration piid:191 ... u/pid:10220/26423 state:started ... usage=USAGE_MEDIA ...`
     * Groups: uid, pid, state.
     */
    private val MEDIA_PLAYER = Regex("""AudioPlaybackConfiguration\b.*\bu/pid:(\d+)/(\d+)\s+state:(\w+)\b.*\busage=USAGE_MEDIA\b""")

    /** `pm list packages -U <pkg>` prints `package:<pkg> uid:<uid>`; null when [pkg] isn't installed. */
    fun uidFromPmList(output: String, pkg: String): Int? =
        output.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("package:$pkg ") }
            ?.let { PM_UID.find(it)?.groupValues?.get(1)?.toIntOrNull() }

    /** Pids owned by [uid] from `ps -A -o PID,UID,NAME`. */
    fun pidsForUid(ps: String, uid: Int): Set<Int> =
        ps.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 2 && it[1] == uid.toString() }
            .mapNotNull { it[0].toIntOrNull() }
            .toSet()

    /**
     * The `PlaybackState` constant of the first session for [pkg] in `dumpsys media_session` (most
     * recent first), or null when the app has no session or no parseable state line.
     */
    fun sessionState(dumpsys: String, pkg: String): Int? {
        val lines = dumpsys.lines()
        for (i in lines.indices) {
            if (SESSION_PACKAGE.find(lines[i])?.groupValues?.get(1) != pkg) continue
            for (j in i + 1 until lines.size) {
                if (SESSION_PACKAGE.containsMatchIn(lines[j])) break
                SESSION_STATE.find(lines[j])?.let { return it.groupValues[1].toInt() }
            }
        }
        return null
    }

    /**
     * Pids that hold a video decoder right now, from the Processes section of
     * `dumpsys media.resource_manager`. A client counts when one of its resources is a video codec,
     * whatever the codec is named. Encoders (`c2.android.avc.encoder`) carry the same resource
     * type, so clients whose name contains `encoder` are skipped.
     */
    fun videoDecoderPids(dumpsys: String): Set<Int> {
        val pids = mutableSetOf<Int>()
        var inProcesses = false
        var pid: Int? = null
        var name = ""
        for (line in dumpsys.lineSequence()) {
            if (!inProcesses) {
                if ("Processes:" in line) inProcesses = true
                continue
            }
            if ("Process Pid override" in line || "Events logs" in line) break
            RM_PID.find(line)?.let { pid = it.groupValues[1].toInt(); name = "" }
            RM_NAME.find(line)?.let { name = it.groupValues[1] }
            val owner = pid
            if (owner != null && RM_VIDEO_CODEC.containsMatchIn(line) && !name.contains("encoder", ignoreCase = true)) {
                pids += owner
            }
        }
        return pids
    }

    /**
     * Video state and the evidence that decided it, or a null state when the reads can't tell.
     *
     * No video decoder held by the app means stopped; with one, the media session says playing or paused.
     */
    fun videoState(session: Int?, player: Boolean): Pair<PlaybackState?, String> {
        val reported = session?.let { "media_session ${stateName(it)}" } ?: "no media session"
        if (!player) return PlaybackState.STOPPED to "$reported, no video decoder"
        return when (session) {
            STATE_PLAYING -> PlaybackState.PLAYING to "$reported + video decoder"
            STATE_PAUSED -> PlaybackState.PAUSED to "$reported + video decoder"
            else -> null to "$reported, video decoder held; can't tell playing from paused"
        }
    }

    /**
     * States (`started`, `paused`, `stopped`, ...) of [uid]'s USAGE_MEDIA players in `dumpsys audio`.
     * Other usages (UI sounds, TTS) are ignored.
     */
    fun mediaPlayerStates(dumpsys: String, uid: Int): List<String> =
        dumpsys.lineSequence()
            .mapNotNull { MEDIA_PLAYER.find(it) }
            .filter { it.groupValues[1].toIntOrNull() == uid }
            .map { it.groupValues[3] }
            .toList()

    /** Audio state and the evidence that decided it: any started player is playing, else any paused one is paused. */
    fun audioState(playerStates: List<String>): Pair<PlaybackState, String> = when {
        "started" in playerStates -> PlaybackState.PLAYING to "dumpsys audio started"
        "paused" in playerStates -> PlaybackState.PAUSED to "dumpsys audio paused"
        playerStates.isEmpty() -> PlaybackState.STOPPED to "no media audio player"
        else -> PlaybackState.STOPPED to "dumpsys audio ${playerStates.distinct().joinToString("/")}"
    }

    private fun stateName(state: Int) = when (state) {
        STATE_PLAYING -> "PLAYING"
        STATE_BUFFERING -> "BUFFERING"
        STATE_PAUSED -> "PAUSED"
        1 -> "STOPPED"
        7 -> "ERROR"
        else -> "state $state"
    }
}
