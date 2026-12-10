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

package maestro.utils

import com.google.common.truth.Truth.assertThat
import maestro.utils.StringUtils.toRegexSafe
import org.junit.jupiter.api.Test

internal class StringUtilsTest {

    @Test
    internal fun `toRegexSafe should escape string if regex is invalid`() {
        // Given
        val input = "*Oświadczam, że zapoznałem się z treścią Regulaminu serwisu i akceptuję jego postanowienia."

        // When
        val regex = input.toRegexSafe()

        // Then
        assertThat(regex.matches(input)).isTrue()
    }

}