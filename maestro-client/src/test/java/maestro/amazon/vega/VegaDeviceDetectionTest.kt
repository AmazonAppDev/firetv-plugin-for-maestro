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

import io.mockk.every
import io.mockk.mockk
import maestro.drivers.VegaDriver
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Unit tests for Vega device detection.
 *
 * Tests verify that:
 * 1. Vega devices are correctly identified from /etc/os-release
 * 2. Non-Vega devices (FireOS, Android) return null for Vega detection
 * 3. Edge cases (missing fields, command failures) are handled gracefully
 */
class VegaDeviceDetectionTest {

    // ==================== Vega Version Detection Tests ====================

    @Test
    fun `detectVegaVersionOrNull should return version for Vega device`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="OS"
            BRANCH_CODE="TV Mainline"
            OS_VERSION="1.2.3"
            BUILD_ID="abc123"
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertEquals("1.2.3", result)
    }

    @Test
    fun `detectVegaVersionOrNull should return null for FireOS device`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="Fire OS"
            VERSION="8.0"
            ID=fireos
            VERSION_ID=8.0
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertNull(result)
    }

    @Test
    fun `detectVegaVersionOrNull should return null for Android device`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="Android"
            VERSION="12"
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertNull(result)
    }

    @Test
    fun `detectVegaVersionOrNull should return null when os-release file missing`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns ""

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertNull(result)
    }

    @Test
    fun `detectVegaVersionOrNull should return null when shell command fails`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } throws RuntimeException("Command failed")

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertNull(result)
    }

    @Test
    fun `detectVegaVersionOrNull should handle NAME=OS without BRANCH_CODE`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="OS"
            OS_VERSION="2.0.0"
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertEquals("2.0.0", result)
    }

    @Test
    fun `detectVegaVersionOrNull should handle BRANCH_CODE TV Mainline without NAME=OS`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="Something Else"
            BRANCH_CODE="TV Mainline"
            OS_VERSION="3.0.0"
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertEquals("3.0.0", result)
    }

    @Test
    fun `detectVegaVersionOrNull should return null when OS_VERSION missing`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="OS"
            BRANCH_CODE="TV Mainline"
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertNull(result)
    }

    @Test
    fun `detectVegaVersionOrNull should handle quoted OS_VERSION`() {
        val mockVdaClient = mockk<VDAClient>()
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="OS"
            OS_VERSION="4.5.6"
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertEquals("4.5.6", result)
    }

    @Test
    fun `detectVegaVersionOrNull should handle Factory branch code`() {
        val mockVdaClient = mockk<VDAClient>()
        // Factory builds also have NAME="OS" — should still detect
        every { mockVdaClient.shell(VegaConstants.OS_RELEASE_CMD, 3L) } returns """
            NAME="OS"
            BRANCH_CODE="Factory"
            OS_VERSION="1.1"
            BUILD_DESC="OS 1.1 (Factory/70)"
        """.trimIndent()

        val result = VegaDriver.detectVegaVersionOrNull(mockVdaClient)

        assertEquals("1.1", result)
    }
}
