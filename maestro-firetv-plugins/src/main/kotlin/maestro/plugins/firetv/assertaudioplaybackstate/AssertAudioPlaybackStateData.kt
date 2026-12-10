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

package maestro.plugins.firetv.assertaudioplaybackstate

/**
 * Command arguments for `assertAudioPlaybackState`. All times are whole seconds.
 *
 * @property appId               Package (Fire OS) or component id (Vega) of the app under test. Supports `${...}`.
 * @property state               Expected audio state: playing, paused or stopped. Supports `${...}`.
 * @property duration            Seconds the state must hold. Null only until a scripted [state] is
 *                               resolved; then [DEFAULT_PLAYING_DURATION_SEC] for playing,
 *                               [DEFAULT_PAUSED_OR_STOPPED_DURATION_SEC] otherwise.
 * @property pollInterval        Seconds between two reads of the device, while waiting and while holding.
 * @property waitForStateTimeout Seconds to wait for [state] to first appear, before the [duration] hold starts.
 * @property maxBufferingTime    Longest continuous not-playing stretch, in seconds, allowed while holding
 *                               playing (rebuffering or an ad-to-content switch); 0 = none. Playing only; a set
 *                               value must be less than [duration]. Null when not set; then the lower of
 *                               [DEFAULT_MAX_BUFFERING_TIME_SEC] and [duration] - 1 for playing.
 */
data class AssertAudioPlaybackStateData(
    val appId: String,
    val state: String,
    val duration: Int? = null,
    val pollInterval: Int = DEFAULT_POLL_INTERVAL_SEC,
    val waitForStateTimeout: Int = DEFAULT_WAIT_FOR_STATE_TIMEOUT_SEC,
    val maxBufferingTime: Int? = null,
) {
    companion object {
        const val DEFAULT_WAIT_FOR_STATE_TIMEOUT_SEC = 60
        const val DEFAULT_PLAYING_DURATION_SEC = 60
        const val DEFAULT_PAUSED_OR_STOPPED_DURATION_SEC = 6
        const val DEFAULT_POLL_INTERVAL_SEC = 1
        const val DEFAULT_MAX_BUFFERING_TIME_SEC = 8
    }
}
