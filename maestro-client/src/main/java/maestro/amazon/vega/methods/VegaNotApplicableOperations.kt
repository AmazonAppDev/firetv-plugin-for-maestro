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

package maestro.amazon.vega.methods

import maestro.Point
import maestro.ScreenRecording
import maestro.SwipeDirection
import org.slf4j.LoggerFactory
import java.io.File

/**
 * Operations that are not applicable for Vega/TV devices.
 *
 * No-ops: Operations that Android/FireOS also silently ignores on TV.
 * Unsupported (throw): Operations where silently succeeding would be misleading.
 */
class VegaNotApplicableOperations {

    // --- No-ops ---

    fun clearAppState(appId: String) {
        LOGGER.debug("clearAppState called for $appId - no-op on Vega")
    }

    fun clearKeychain() {
        LOGGER.debug("clearKeychain called - no-op on Vega")
    }

    fun setPermissions(appId: String, permissions: Map<String, String>) {
        LOGGER.debug("setPermissions called for $appId - no-op on Vega")
    }

    fun isAirplaneModeEnabled(): Boolean = false

    // --- Unsupported ---

    fun setAirplaneMode(enabled: Boolean) {
        throw UnsupportedOperationException("Airplane mode not applicable for TV devices")
    }

    fun setLocation(latitude: Double, longitude: Double) {
        throw UnsupportedOperationException("setLocation not applicable for TV devices")
    }

    fun setProxy(host: String, port: Int) {
        throw UnsupportedOperationException("setProxy not applicable for TV devices")
    }

    fun resetProxy() {
        throw UnsupportedOperationException("resetProxy not applicable for TV devices")
    }

    fun addMedia(mediaFiles: List<File>) {
        throw UnsupportedOperationException("addMedia not applicable for TV devices")
    }

    fun swipe(start: Point, end: Point, durationMs: Long) {
        throw UnsupportedOperationException("swipe not applicable on D-pad TV. Use pressKey with Remote Dpad directions instead.")
    }

    fun swipe(swipeDirection: SwipeDirection, durationMs: Long) {
        throw UnsupportedOperationException("swipe not applicable on D-pad TV. Use pressKey with Remote Dpad directions instead.")
    }

    fun swipe(elementPoint: Point, direction: SwipeDirection, durationMs: Long) {
        throw UnsupportedOperationException("swipe not applicable on D-pad TV. Use pressKey with Remote Dpad directions instead.")
    }

    fun scrollVertical() {
        throw UnsupportedOperationException("scrollVertical not applicable on D-pad TV. Use repeat + pressKey with Remote Dpad Down instead.")
    }

    fun startScreenRecording(out: okio.Sink): ScreenRecording {
        throw UnsupportedOperationException("startScreenRecording not available in Automation Toolkit API")
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaNotApplicableOperations::class.java)
    }
}
