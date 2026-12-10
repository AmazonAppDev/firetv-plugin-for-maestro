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

import maestro.plugins.firetv.shared.PlaybackStateGrader
import maestro.MaestroException
import maestro.plugins.PluginExecutionContext
import maestro.plugins.sdk.media.PlaybackState
import org.slf4j.LoggerFactory

/**
 * `assertAudioPlaybackState` validation: waits for the app's audio state, holds it for the duration
 * and grades it. Device reads come from `context.pluginsdk.media`.
 */
internal object AssertAudioPlaybackStateValidator {

    private val logger = LoggerFactory.getLogger(this::class.java)

    /** Fails the command with an [MaestroException.AssertionFailure] when the state doesn't hold. */
    fun validate(data: AssertAudioPlaybackStateData, context: PluginExecutionContext) {
        val appId = data.appId
        // state was validated and duration defaulted in evaluateScripts.
        val expect = PlaybackState.valueOf(data.state.uppercase())
        val holdSec = requireNotNull(data.duration)
        val summary = "$appId, audio ${expect.name.lowercase()} for $holdSec s"

        val failure = waitAndHold(appId, data, expect, holdSec, context)
        logger.info("[assertAudioPlaybackState] $summary: ${failure ?: "PASS"}")
        if (failure != null) {
            val message = "assertAudioPlaybackState failed for $summary: $failure"
            throw MaestroException.AssertionFailure(message, context.maestro.viewHierarchy().root, message)
        }
    }

    /** Returns why the state didn't hold, or null when it did. */
    private fun waitAndHold(
        appId: String,
        data: AssertAudioPlaybackStateData,
        expect: PlaybackState,
        holdSec: Int,
        context: PluginExecutionContext,
    ): String? {
        val media = context.pluginsdk.media

        // 1. Wait for the expected state.
        if (!media.waitForAudioPlaybackState(appId, expect, data.waitForStateTimeout.toLong(), data.pollInterval.toLong())) {
            return "audio not ${expect.name.lowercase()} within ${data.waitForStateTimeout} s"
        }

        // 2. Hold the state for the duration and grade it.
        return PlaybackStateGrader.holdAndGrade(
            "assertAudioPlaybackState", "audio", appId, expect, holdSec, data.pollInterval, data.maxBufferingTime,
        ) { media.getAudioPlaybackState(appId) }
    }
}
