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

package maestro

import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import org.junit.jupiter.api.Test

/**
 * Maestro Cloud uses Gson for serialization. This test ensures that Point class
 * can be deserialized correctly.
 *
 * See https://github.com/mobile-dev-inc/maestro/pull/627
 */
internal class PointTest {

    @Test
    internal fun `Deserialize Point`() {
        // Given
        val json = """
            {
                "x": 1,
                "y": 2
            }
        """.trimIndent()

        // When
        val point = Gson().fromJson(json, Point::class.java)

        // Then
        assertThat(point).isEqualTo(Point(1, 2))
    }
}
