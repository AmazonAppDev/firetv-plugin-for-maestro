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

import maestro.Maestro
import maestro.plugins.sdk.media.MediaClient
import maestro.plugins.sdk.media.PlaybackState

/**
 * Vega media client.
 *
 * Each video read runs `vlcm list` and, while the app is visible, reads the graphics compositor's
 * `Media Playback Active` flag from `graphicsutility -d`. Each audio read runs `vlcm list` (the
 * app's pid) and `vlcm dump-state` (its sessions).
 */
class VegaMediaClient internal constructor(
    maestro: Maestro,
) : MediaClient(maestro) {

    private companion object {
        const val VLCM_LIST_CMD = "vlcm list"
        const val VLCM_DUMP_STATE_CMD = "vlcm dump-state"
        const val MEDIA_PLAYBACK_ACTIVE_CMD = "graphicsutility -d"
    }

    /** An app process on this device. */
    private data class AppProcess(val appId: String, val pid: Int)

    /**
     * App processes seen playing (visible with media playback active), kept across reads so a later
     * read knows the app had a player and isn't just sitting on its browse screen. Orchestra builds
     * a new SDK when a flow starts and after each `switchTo`, so the set only covers the current
     * device and starts empty after a switch.
     */
    private val processesSeenPlaying = mutableSetOf<AppProcess>()

    override fun getVideoPlaybackState(appId: String): PlaybackState? {
        val entry = VegaMediaParsers.findVlcmListEntry(maestro.driver.shell(VLCM_LIST_CMD), appId)
        val pid = entry?.pid
        // The flag is device-wide, so it only counts while the app is visible.
        val playbackActive = if (pid != null && entry.state == "VISIBLE") {
            VegaMediaParsers.mediaPlaybackActive(maestro.driver.shell(MEDIA_PLAYBACK_ACTIVE_CMD))
        } else {
            null
        }
        processesSeenPlaying.removeIf { it.appId == appId && it.pid != pid }
        val process = pid?.let { AppProcess(appId, it) }
        if (process != null && playbackActive == true) processesSeenPlaying += process
        val (state, source) = VegaMediaParsers.videoState(entry, playbackActive, process != null && process in processesSeenPlaying)
        logger.debug("Video playback state for $appId: ${state ?: "unknown"} ($source)")
        return state
    }

    override fun getAudioPlaybackState(appId: String): PlaybackState? {
        val entry = VegaMediaParsers.findVlcmListEntry(maestro.driver.shell(VLCM_LIST_CMD), appId)
        val sessions = entry?.pid?.let { VegaMediaParsers.appSessions(maestro.driver.shell(VLCM_DUMP_STATE_CMD), appId, it) }
        val (state, source) = VegaMediaParsers.audioState(entry, sessions)
        logger.debug("Audio playback state for $appId: ${state ?: "unknown"} ($source)")
        return state
    }
}
