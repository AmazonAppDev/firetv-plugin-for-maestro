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

package maestro.plugins.firetv.assertvideoplaybackstate

import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import maestro.plugins.sdk.media.PlaybackState

/**
 * Plugin command: assertVideoPlaybackState
 *
 * Asserts that an app's video is playing, paused or stopped, and that the state holds for a
 * duration ([AssertVideoPlaybackStateValidator]). Reads come from `context.pluginsdk.media`, which uses
 * platform services only (Fire OS: media_session and media.resource_manager; Vega: vlcm and the
 * graphics compositor).
 *
 * YAML usage:
 *   - assertVideoPlaybackState:
 *       appId: com.example.music            # required
 *       state: playing                       # required: playing | paused | stopped
 *       duration: 60                         # secs to hold the state (default 60 playing, 6 otherwise)
 *       pollInterval: 1                      # secs between reads (default 1)
 *       waitForStateTimeout: 60              # secs to wait for the state before the hold (default 60)
 *       maxBufferingTime: 8                  # playing only: longest not-playing stretch in secs, < duration (default 8, or duration - 1 if lower; 0 = none)
 */
class AssertVideoPlaybackStatePlugin : CommandPlugin<AssertVideoPlaybackStateData> {

    override val commandName = "assertVideoPlaybackState"
    override val commandClass = AssertVideoPlaybackStateData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): AssertVideoPlaybackStateData {
        val map = yamlContent as? Map<*, *>
            ?: throw PluginValidationException(
                commandName,
                "expects a map with 'appId' and 'state', got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        val unknown = map.keys.map { it.toString() }.filterNot { it in KEYS }
        if (unknown.isNotEmpty()) {
            throw PluginValidationException(commandName, "unknown key(s) ${unknown.joinToString()}; valid keys: ${KEYS.joinToString()}")
        }

        val appId = when (val raw = map["appId"]) {
            null -> throw PluginValidationException(commandName, "missing required 'appId'")
            !is String -> throw PluginValidationException(commandName, "'appId' must be a string, got: ${raw::class.simpleName}")
            else -> raw.trim()
        }
        // appId is interpolated into shell commands, so it must be a dotted package or component id.
        if ("\${" !in appId && !APP_ID.matches(appId)) {
            throw PluginValidationException(commandName, "'appId' must be a package or component id like com.example.app, got: '$appId'")
        }

        val state = when (val raw = map["state"]) {
            null -> throw PluginValidationException(commandName, "missing required 'state'")
            !is String -> throw PluginValidationException(commandName, "'state' must be a string, got: ${raw::class.simpleName}")
            else -> raw.trim()
        }
        if ("\${" !in state && PlaybackState.values().none { it.name.equals(state, ignoreCase = true) }) {
            throw PluginValidationException(commandName, "'state' must be one of playing, paused, stopped, got: '$state'")
        }
        val playing = state.equals(PlaybackState.PLAYING.name, ignoreCase = true)

        val seconds = listOf("duration", "pollInterval", "waitForStateTimeout").filter { map.containsKey(it) }.associateWith { key ->
            val value = map[key] as? Int ?: throw PluginValidationException(
                commandName,
                "'$key' must be a whole number of seconds, got: ${map[key]?.let { it::class.simpleName } ?: "null"}"
            )
            if (value <= 0) throw PluginValidationException(commandName, "'$key' must be greater than 0")
            value
        }
        val maxBufferingTime = if (!map.containsKey("maxBufferingTime")) {
            null
        } else {
            val value = map["maxBufferingTime"] as? Int ?: throw PluginValidationException(
                commandName,
                "'maxBufferingTime' must be a whole number of seconds, got: ${map["maxBufferingTime"]?.let { it::class.simpleName } ?: "null"}"
            )
            if (value < 0) throw PluginValidationException(commandName, "'maxBufferingTime' must be 0 or more")
            if ("\${" !in state && !playing) {
                throw PluginValidationException(commandName, "'maxBufferingTime' only applies to state: playing")
            }
            value
        }

        return AssertVideoPlaybackStateData(
            appId = appId,
            state = state,
            // A scripted state gets its default duration in evaluateScripts, once its value is known.
            duration = seconds["duration"] ?: when {
                "\${" in state -> null
                playing -> AssertVideoPlaybackStateData.DEFAULT_PLAYING_DURATION_SEC
                else -> AssertVideoPlaybackStateData.DEFAULT_PAUSED_OR_STOPPED_DURATION_SEC
            },
            pollInterval = seconds["pollInterval"] ?: AssertVideoPlaybackStateData.DEFAULT_POLL_INTERVAL_SEC,
            waitForStateTimeout = seconds["waitForStateTimeout"] ?: AssertVideoPlaybackStateData.DEFAULT_WAIT_FOR_STATE_TIMEOUT_SEC,
            maxBufferingTime = maxBufferingTime,
        )
    }

    override fun getDescription(commandData: AssertVideoPlaybackStateData): String =
        "Assert video playback state: ${commandData.appId} ${commandData.state.lowercase()}" +
            (commandData.duration?.let { " for $it s" } ?: "")

    override fun evaluateScripts(commandData: AssertVideoPlaybackStateData, jsEngine: JsEngine): AssertVideoPlaybackStateData {
        val appId = commandData.appId.evaluateScripts(jsEngine).trim()
        if (!APP_ID.matches(appId)) {
            throw PluginValidationException(commandName, "'appId' must be a package or component id like com.example.app, got: '$appId'")
        }
        // Validate the resolved state (not the literal), so a scripted "${STATE}" is judged on its value.
        val state = commandData.state.evaluateScripts(jsEngine).trim()
        if (PlaybackState.values().none { it.name.equals(state, ignoreCase = true) }) {
            throw PluginValidationException(commandName, "'state' must be one of playing, paused, stopped, got: '$state'")
        }
        val playing = state.equals(PlaybackState.PLAYING.name, ignoreCase = true)
        val duration = commandData.duration ?: if (playing) {
            AssertVideoPlaybackStateData.DEFAULT_PLAYING_DURATION_SEC
        } else {
            AssertVideoPlaybackStateData.DEFAULT_PAUSED_OR_STOPPED_DURATION_SEC
        }
        if (!playing && commandData.maxBufferingTime != null) {
            throw PluginValidationException(commandName, "'maxBufferingTime' only applies to state: playing")
        }
        // When not set, the default is kept below duration so a short hold can still fail on a stall.
        val maxBufferingTime = if (playing) {
            commandData.maxBufferingTime ?: minOf(AssertVideoPlaybackStateData.DEFAULT_MAX_BUFFERING_TIME_SEC, duration - 1)
        } else {
            null
        }
        // A set value must be below duration: a stall can't outlast a hold no longer than the allowed buffering time.
        if (maxBufferingTime != null && maxBufferingTime >= duration) {
            throw PluginValidationException(
                commandName,
                "'maxBufferingTime' ($maxBufferingTime s) must be less than 'duration' ($duration s)"
            )
        }
        return commandData.copy(appId = appId, state = state, duration = duration, maxBufferingTime = maxBufferingTime)
    }

    /**
     * One handler for both platforms: `context.pluginsdk.media` does the platform reads. Returns true
     * even though this is an assertion: it blocks for the whole hold, and true resets Orchestra's
     * last-interaction clock so the next element lookup keeps its full timeout (the same reason
     * recoverDevice returns true).
     */
    private val playbackHandler = object : PlatformHandler<AssertVideoPlaybackStateData> {
        override fun execute(commandData: AssertVideoPlaybackStateData, context: PluginExecutionContext): Boolean {
            AssertVideoPlaybackStateValidator.validate(commandData, context)
            return true
        }
    }

    override val androidHandler: PlatformHandler<AssertVideoPlaybackStateData> = playbackHandler
    override val vegaHandler: PlatformHandler<AssertVideoPlaybackStateData> = playbackHandler

    companion object {
        private val KEYS = listOf("appId", "state", "duration", "pollInterval", "waitForStateTimeout", "maxBufferingTime")
        private val APP_ID = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+""")
    }
}
