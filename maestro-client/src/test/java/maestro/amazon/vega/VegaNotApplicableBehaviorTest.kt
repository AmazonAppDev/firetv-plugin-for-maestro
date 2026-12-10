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

package maestro.amazon.vega

import maestro.amazon.vega.methods.VegaNotApplicableOperations
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

/**
 * Tests for VegaNotApplicableOperations — methods that don't apply to TV devices.
 *
 * These are NOT "not yet implemented" methods (future work).
 * These are methods that will NEVER be applicable for TV platform:
 * - Swipe: TV uses D-pad navigation, not touch
 * - GPS location: TV devices don't have GPS
 * - Proxy: Network configuration managed at system level
 * - Media: Not supported on TV devices
 * - Airplane mode: TV devices are typically stationary
 */
class VegaNotApplicableBehaviorTest {

    private val notApplicableOps = VegaNotApplicableOperations()

    // ==================== No-ops (should not throw) ====================

    @Test
    fun `clearAppState should be no-op for TV devices`() {
        assertDoesNotThrow {
            notApplicableOps.clearAppState("com.example.app")
        }
    }

    @Test
    fun `clearKeychain should be no-op for TV devices`() {
        assertDoesNotThrow {
            notApplicableOps.clearKeychain()
        }
    }

    @Test
    fun `setPermissions should be no-op for TV devices`() {
        assertDoesNotThrow {
            notApplicableOps.setPermissions("com.example.app", mapOf("camera" to "allow"))
        }
    }

    @Test
    fun `isAirplaneModeEnabled should always return false for TV`() {
        val result = notApplicableOps.isAirplaneModeEnabled()
        assertFalse(result)
    }

    // ==================== Unsupported (should throw) ====================

    @Test
    fun `setAirplaneMode should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.setAirplaneMode(true)
        }
    }

    @Test
    fun `setLocation should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.setLocation(37.7749, -122.4194)
        }
    }

    @Test
    fun `setProxy should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.setProxy("proxy.example.com", 8080)
        }
    }

    @Test
    fun `resetProxy should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.resetProxy()
        }
    }

    @Test
    fun `addMedia should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.addMedia(listOf(File("/tmp/video.mp4")))
        }
    }

    @Test
    fun `swipe with points should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.swipe(maestro.Point(0, 0), maestro.Point(100, 100), 300)
        }
    }

    @Test
    fun `swipe with direction should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.swipe(maestro.SwipeDirection.UP, 300)
        }
    }

    @Test
    fun `swipe with element and direction should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.swipe(maestro.Point(100, 100), maestro.SwipeDirection.DOWN, 300)
        }
    }

    @Test
    fun `scrollVertical should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.scrollVertical()
        }
    }

    @Test
    fun `startScreenRecording should throw UnsupportedOperationException for TV`() {
        assertThrows<UnsupportedOperationException> {
            notApplicableOps.startScreenRecording(okio.Buffer())
        }
    }
}
