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

package maestro.drivers

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VegaDriverWaitTest {

    @Test
    fun `wait budgets round up to whole seconds and never reach zero`() {
        val cases = mapOf(
            Long.MIN_VALUE to 1L, -5L to 1L, 0L to 1L, 1L to 1L, 999L to 1L, 1_000L to 1L,
            1_001L to 2L, 1_500L to 2L, 2_000L to 2L, 180_000L to 180L, Long.MAX_VALUE to 9_223_372_036_854_776L,
        )
        cases.forEach { (ms, seconds) -> assertEquals(seconds, VegaDriver.vdaWaitSeconds(ms), "$ms ms") }
    }
}
