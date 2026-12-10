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

import maestro.Maestro
import maestro.plugins.sdk.media.MediaClientInterface
import maestro.plugins.sdk.media.PlaybackState
import maestro.utils.MaestroTimer
import org.slf4j.LoggerFactory

/**
 * Abstract base for platform-specific media clients.
 */
abstract class MediaClient protected constructor(
    protected val maestro: Maestro,
) : MediaClientInterface {

    protected val logger = LoggerFactory.getLogger(this::class.java)

    abstract override fun getVideoPlaybackState(appId: String): PlaybackState?

    /**
     * Shared by both platforms. The first read runs up front: retryUntilTrue sleeps its interval
     * BEFORE invoking the block, so going straight into the loop would idle for [pollIntervalSeconds] first.
     */
    override fun waitForVideoPlaybackState(
        appId: String,
        state: PlaybackState,
        timeoutSeconds: Long,
        pollIntervalSeconds: Long,
    ): Boolean {
        val onReadError = { e: Exception ->
            logger.warn("Video playback state read for $appId failed, will retry: ${e.message}")
        }
        val reached = try {
            getVideoPlaybackState(appId) == state
        } catch (e: Exception) {
            onReadError(e)
            false
        }
        return reached || MaestroTimer.retryUntilTrue(timeoutSeconds * 1000L, pollIntervalSeconds * 1000L, onException = onReadError) {
            getVideoPlaybackState(appId) == state
        }
    }

    abstract override fun getAudioPlaybackState(appId: String): PlaybackState?

    /**
     * Shared by both platforms. The first read runs up front: retryUntilTrue sleeps its interval
     * BEFORE invoking the block, so going straight into the loop would idle for [pollIntervalSeconds] first.
     */
    override fun waitForAudioPlaybackState(
        appId: String,
        state: PlaybackState,
        timeoutSeconds: Long,
        pollIntervalSeconds: Long,
    ): Boolean {
        val onReadError = { e: Exception ->
            logger.warn("Audio playback state read for $appId failed, will retry: ${e.message}")
        }
        val reached = try {
            getAudioPlaybackState(appId) == state
        } catch (e: Exception) {
            onReadError(e)
            false
        }
        return reached || MaestroTimer.retryUntilTrue(timeoutSeconds * 1000L, pollIntervalSeconds * 1000L, onException = onReadError) {
            getAudioPlaybackState(appId) == state
        }
    }
}
