/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

import maestro.utils.DepthTracker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class DepthTrackerTest {

    @BeforeEach
    fun setUp() {
        DepthTracker.trackDepth(0)
    }

    @Test
    fun `trackDepth should update currentDepth and maxDepth`() {
        DepthTracker.trackDepth(10)
        assertEquals(10, DepthTracker.getMaxDepth())
    }

    @Test
    fun `getMaxDepth should return the maximum depth tracked`() {
        DepthTracker.trackDepth(3)
        DepthTracker.trackDepth(2)
        DepthTracker.trackDepth(5)

        assertEquals(5, DepthTracker.getMaxDepth())
    }
}