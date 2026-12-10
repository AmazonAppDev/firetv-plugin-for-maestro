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
import org.junit.jupiter.api.Test

internal class UiElementTest {

    private val screenHeight = 1280
    private val screenWidth = 720

    @Test
    internal fun `check visible percentage on screen - full`() {
        val element = UiElement(
            TreeNode(),
            bounds = Bounds(
                x = 50,
                y = 50,
                width = 200,
                height = 100
            )
        )
        val percent = element.getVisiblePercentage(screenWidth, screenHeight)
        assertThat(percent).isEqualTo(1)
    }

    @Test
    internal fun `check visible percentage on screen - left bottom 15 percent`() {
        val element = UiElement(
            TreeNode(),
            bounds = Bounds(
                x = -50,
                y = 1260,
                width = 200,
                height = 100
            )
        )
        val percent = element.getVisiblePercentage(screenWidth, screenHeight)
        assertThat(percent).isEqualTo(0.15)
    }

    @Test
    internal fun `check visible percentage on screen - right bottom 10 percent`() {
        val element = UiElement(
            TreeNode(),
            bounds = Bounds(
                x = 680,
                y = 1200,
                width = 200,
                height = 100
            )
        )
        val percent = element.getVisiblePercentage(screenWidth, screenHeight)
        assertThat(percent).isEqualTo(0.16)
    }

    @Test
    internal fun `check visible percentage on screen - out of bounds`() {
        val element = UiElement(
            TreeNode(),
            bounds = Bounds(
                x = -200,
                y = 1300,
                width = 200,
                height = 100
            )
        )

        val percent = element.getVisiblePercentage(screenWidth, screenHeight)
        assertThat(percent).isEqualTo(0)
    }
}