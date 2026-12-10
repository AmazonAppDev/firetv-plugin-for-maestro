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

package maestro.plugins.sdk.media.vega

import maestro.plugins.sdk.media.PlaybackState

/**
 * Pure parsers and the video and audio state rules for the Vega media reads. Sources are Vega
 * platform services (lifecycle manager, graphics compositor), not app or chip log lines.
 */
internal object VegaMediaParsers {

    /** `InstId: 4664, id: com.example.video.main, state: FOREGROUND, type: I, ...` from `vlcm dump-state`. */
    private val DUMP_STATE_INSTANCE = Regex("""InstId:\s*\d+,\s*id:\s*([A-Za-z0-9._]+),\s*state:\s*(\w+),\s*type:\s*I\b""")
    private val SESSION_NAME = Regex(""""([^"]+)"""")
    /** `  PID 2030  category=Foreground  held=Normal`: a process block under `SessionStateManager:` (newer Vega OS 2.x builds). */
    private val SESSION_MANAGER_PID = Regex("""^\s+PID\s+(\d+)\s""")
    /** `      - audio-playback`: one session under a process block's `sessions:` line. */
    private val SESSION_MANAGER_ITEM = Regex("""^\s+-\s+(\S+)\s*$""")

    /** One UI instance in `vlcm dump-state`; [sessions] is null when it has no App Session line. */
    data class AppInstance(val id: String, val state: String, val sessions: Set<String>?)

    /**
     * [appId]'s UI instance in `vlcm dump-state`, with the session names from the line after its
     * instance line: `App Session: [state: active, sessions: ({"audio-playback", "media-playback", ...})]`.
     * Matches the id exactly, or else a component of that package, preferring the FOREGROUND one.
     * Null when the app has no UI instance.
     */
    fun findAppInstance(dumpState: String, appId: String): AppInstance? {
        val lines = dumpState.lines()
        val instances = lines.indices.mapNotNull { i ->
            val instance = DUMP_STATE_INSTANCE.find(lines[i]) ?: return@mapNotNull null
            val sessionLine = lines.getOrNull(i + 1)?.takeIf { it.trimStart().startsWith("App Session:") }
            val sessions = sessionLine?.let { line -> SESSION_NAME.findAll(line).map { it.groupValues[1] }.toSet() }
            AppInstance(instance.groupValues[1], instance.groupValues[2].uppercase(), sessions)
        }
        return instances.firstOrNull { it.id == appId }
            ?: instances.filter { it.id.startsWith("$appId.") }.maxByOrNull { it.state == "FOREGROUND" }
    }

    /**
     * Audio state and the evidence that decided it, or a null state when the reads can't tell, from
     * the app's lifecycle-manager sessions: an `audio-playback` session is held only while audio
     * plays; `media-playback` stays while paused and is released when the app leaves its player.
     */
    fun audioState(entry: VlcmEntry?, sessions: Set<String>?): Pair<PlaybackState?, String> = when {
        entry?.pid == null -> PlaybackState.STOPPED to "app not running"
        sessions == null -> null to "app's sessions not found in vlcm dump-state"
        "audio-playback" in sessions -> PlaybackState.PLAYING to "session audio-playback"
        "media-playback" in sessions -> PlaybackState.PAUSED to "session media-playback, no audio-playback"
        else -> PlaybackState.STOPPED to "no media session"
    }

    /**
     * Sessions held by [appId], whose process is [pid], in `vlcm dump-state`, or null when neither
     * layout has them.
     */
    fun appSessions(dumpState: String, appId: String, pid: Int): Set<String>? {
        val lines = dumpState.lines()
        val start = lines.indexOfFirst { it.trimEnd() == "SessionStateManager:" }
        if (start < 0) return findAppInstance(dumpState, appId)?.sessions
        val sessions = mutableSetOf<String>()
        var inProcess = false
        var inSessions = false
        for (line in lines.drop(start + 1)) {
            if (line.isNotEmpty() && !line.first().isWhitespace()) break
            val process = SESSION_MANAGER_PID.find(line)
            if (process != null) {
                inProcess = process.groupValues[1].toIntOrNull() == pid
                inSessions = false
                continue
            }
            val item = SESSION_MANAGER_ITEM.find(line)
            when {
                inProcess && line.trim() == "sessions:" -> inSessions = true
                inSessions && item != null -> sessions += item.groupValues[1]
                else -> inSessions = false
            }
        }
        return sessions
    }

    /** One `vlcm list` row for the target. */
    data class VlcmEntry(val id: String, val pid: Int?, val state: String)

    /**
     * A `vlcm list` row: `<application> <type> <pid> <id> <state> ...`. Long ids can run into the type
     * column with no space (`...monitorS  4623 12 READY`), so the row is matched rather than split.
     */
    private val VLCM_ROW = Regex("""^\s*(\S+?)\s*([SI])\s+(\S+)\s+\d+\s+([A-Za-z_]+)\b""")

    /**
     * The UI instance (`type I`) of [appId] in `vlcm list`: an exact id match, or else a component of
     * that package (`com.example.browser` matches `com.example.browser.main`). Services (`type S`) are
     * skipped, since a package's background service can share its prefix.
     */
    fun findVlcmListEntry(vlcmList: String, appId: String): VlcmEntry? {
        val rows = vlcmList.lineSequence()
            .filterNot { it.trim().startsWith("application", ignoreCase = true) }
            .mapNotNull { VLCM_ROW.find(it) }
            .filter { it.groupValues[2] == "I" }
            .map { VlcmEntry(it.groupValues[1], it.groupValues[3].toIntOrNull(), it.groupValues[4].uppercase()) }
            .toList()
        return rows.firstOrNull { it.id == appId }
            ?: rows.filter { it.id.startsWith("$appId.") }.maxByOrNull { it.state == "VISIBLE" }
    }

    /**
     * The `Media Playback Active: .................... 1` flag from `graphicsutility -d` (its last
     * token), or null when the line is missing or its value isn't 0 or 1.
     */
    fun mediaPlaybackActive(output: String): Boolean? =
        when (output.lineSequence().firstOrNull { it.contains("Media Playback Active", ignoreCase = true) }
            ?.trim()?.split(Regex("\\s+"))?.lastOrNull()) {
            "1" -> true
            "0" -> false
            else -> null
        }

    /**
     * Video state and the evidence that decided it, or a null state when the reads can't tell. The
     * Media Playback Active flag is device-wide, so it only counts while the app is visible. With the
     * flag at 0, a visible app that played earlier is paused; one that never played can't be told
     * apart from an app sitting on its browse screen. A flag that couldn't be read ([playbackActive]
     * null) tells nothing.
     */
    fun videoState(entry: VlcmEntry?, playbackActive: Boolean?, playedBefore: Boolean): Pair<PlaybackState?, String> = when {
        entry == null -> PlaybackState.STOPPED to "app not running"
        entry.state != "VISIBLE" -> PlaybackState.STOPPED to "app ${entry.state.lowercase()}, not visible"
        playbackActive == null -> null to "app visible, Media Playback Active flag not found"
        playbackActive -> PlaybackState.PLAYING to "app visible + Media Playback Active=1"
        playedBefore -> PlaybackState.PAUSED to "app visible, Media Playback Active=0 since it was playing"
        else -> null to "app visible, Media Playback Active=0, and it hasn't played yet"
    }
}
