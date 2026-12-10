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

import maestro.Maestro
import maestro.plugins.sdk.media.MediaClient
import maestro.plugins.sdk.media.PlaybackState

/**
 * Android/FireOS media client.
 *
 * Each read runs `ps` (the app's pids); `pm list packages` (the app's uid) runs only when the uid
 * isn't cached yet or the cached uid has no running process, so a reinstall is picked up. Video
 * then runs `dumpsys media_session` and `dumpsys media.resource_manager`, and audio runs
 * `dumpsys audio`. Each dump takes about 1 s.
 */
class AndroidMediaClient internal constructor(
    maestro: Maestro,
) : MediaClient(maestro) {

    private companion object {
        const val PM_LIST_PACKAGES_CMD = "pm list packages -U %s"
        const val PS_CMD = "ps -A -o PID,UID,NAME"
        const val DUMPSYS_MEDIA_SESSION_CMD = "dumpsys media_session"
        const val DUMPSYS_RESOURCE_MANAGER_CMD = "dumpsys media.resource_manager"
        const val DUMPSYS_AUDIO_CMD = "dumpsys audio"
    }

    private val uids = mutableMapOf<String, Int>()

    override fun getVideoPlaybackState(appId: String): PlaybackState? {
        val (uid, pids) = appProcesses(appId)
        val (state, source) = if (pids.isEmpty()) {
            PlaybackState.STOPPED to if (uid == null) "app not installed" else "app not running"
        } else {
            val session = AndroidMediaParsers.sessionState(maestro.driver.shell(DUMPSYS_MEDIA_SESSION_CMD), appId)
            val player = AndroidMediaParsers.videoDecoderPids(maestro.driver.shell(DUMPSYS_RESOURCE_MANAGER_CMD)).any { it in pids }
            AndroidMediaParsers.videoState(session, player)
        }
        logger.debug("Video playback state for $appId: ${state ?: "unknown"} ($source)")
        return state
    }

    override fun getAudioPlaybackState(appId: String): PlaybackState {
        val (uid, pids) = appProcesses(appId)
        val (state, source) = if (uid == null || pids.isEmpty()) {
            PlaybackState.STOPPED to if (uid == null) "app not installed" else "app not running"
        } else {
            AndroidMediaParsers.audioState(AndroidMediaParsers.mediaPlayerStates(maestro.driver.shell(DUMPSYS_AUDIO_CMD), uid))
        }
        logger.debug("Audio playback state for $appId: $state ($source)")
        return state
    }

    /** The app's uid and running pids; the uid is re-read whenever the cached one has no processes. */
    private fun appProcesses(appId: String): Pair<Int?, Set<Int>> {
        val ps = maestro.driver.shell(PS_CMD)
        uids[appId]?.let { cached ->
            val pids = AndroidMediaParsers.pidsForUid(ps, cached)
            if (pids.isNotEmpty()) return cached to pids
        }
        val uid = AndroidMediaParsers.uidFromPmList(maestro.driver.shell(PM_LIST_PACKAGES_CMD.format(appId)), appId)
        if (uid == null) {
            uids.remove(appId)
            return null to emptySet()
        }
        uids[appId] = uid
        return uid to AndroidMediaParsers.pidsForUid(ps, uid)
    }
}
