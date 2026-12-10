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

package maestro.plugins.sdk.media

/**
 * Playback state of an app's video or audio.
 *
 * - [PLAYING]: the app has a player and its video or audio is advancing.
 * - [PAUSED]: the app has a player but its video or audio isn't advancing.
 * - [STOPPED]: the app has no player: it isn't running (e.g. after `stopApp`), or on Android it
 *   released its video decoder (e.g. after leaving the player). For audio, also when the app has
 *   no media audio output.
 */
enum class PlaybackState { PLAYING, PAUSED, STOPPED }

/**
 * Media client — media playback reads for an app.
 * Access via context.pluginsdk.media
 *
 * Reads platform services only, so the same rules hold on every SoC:
 * - Android/Fire OS video: `dumpsys media_session` + the video decoder the app holds in
 *   `dumpsys media.resource_manager`.
 * - Android/Fire OS audio: the app's media players in `dumpsys audio`.
 * - Vega video: the app's `vlcm list` row + the graphics compositor's `Media Playback Active` flag
 *   from `graphicsutility -d`.
 * - Vega audio: the app's session list in `vlcm dump-state`.
 */
interface MediaClientInterface {

    companion object {
        /** Default upper bound, in seconds, on how long the wait methods wait for the state. */
        const val DEFAULT_WAIT_TIMEOUT_SECONDS = 60L

        /** Default time, in seconds, between reads in the wait methods. */
        const val DEFAULT_POLL_INTERVAL_SECONDS = 1L
    }

    /**
     * Reads [appId]'s video playback state once.
     *
     * Returns [PlaybackState.STOPPED] when the app isn't running, or null when the device's signals
     * can't tell (Android: a video decoder held with no usable media session; Vega: the app is
     * visible with playback inactive and hasn't been read as playing before, so paused can't be
     * told apart from its browse screen, or the playback flag couldn't be read).
     *
     * @param appId Android package name, or Vega package / component id (e.g. `com.example.video`).
     */
    fun getVideoPlaybackState(appId: String): PlaybackState?

    /**
     * Polls [getVideoPlaybackState] until it returns [state]. Reads once right away, then every
     * [pollIntervalSeconds]; a failed read is logged and retried.
     *
     * @param timeoutSeconds Maximum time to wait (defaults to [DEFAULT_WAIT_TIMEOUT_SECONDS]).
     * @param pollIntervalSeconds Time between reads (defaults to [DEFAULT_POLL_INTERVAL_SECONDS]).
     * @return true if [state] was read within [timeoutSeconds], false otherwise.
     */
    fun waitForVideoPlaybackState(
        appId: String,
        state: PlaybackState,
        timeoutSeconds: Long = DEFAULT_WAIT_TIMEOUT_SECONDS,
        pollIntervalSeconds: Long = DEFAULT_POLL_INTERVAL_SECONDS,
    ): Boolean

    /**
     * Reads [appId]'s audio playback state once.
     *
     * Returns [PlaybackState.STOPPED] when the app isn't running or has no media audio output, or
     * null when the device's signals can't tell.
     *
     * @param appId Android package name, or Vega package / component id (e.g. `com.example.video`).
     */
    fun getAudioPlaybackState(appId: String): PlaybackState?

    /** Polls [getAudioPlaybackState] until it returns [state]; same contract as [waitForVideoPlaybackState]. */
    fun waitForAudioPlaybackState(
        appId: String,
        state: PlaybackState,
        timeoutSeconds: Long = DEFAULT_WAIT_TIMEOUT_SECONDS,
        pollIntervalSeconds: Long = DEFAULT_POLL_INTERVAL_SECONDS,
    ): Boolean
}
