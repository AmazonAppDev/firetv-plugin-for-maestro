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

package maestro.orchestra

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class MaestroCommandTest {
    @Test
    fun `description (no commands)`() {
        // given
        val maestroCommand = MaestroCommand(null)

        // when
        val description = maestroCommand.description()

        // then
        assertThat(description)
            .isEqualTo("No op")
    }

    @Test
    fun `description (at least one command)`() {
        // given
        val maestroCommand = MaestroCommand(BackPressCommand())

        // when
        val description = maestroCommand.description()

        // then
        assertThat(description)
            .isEqualTo("Press back")
    }

    @Test
    fun `description (with a label)`() {
        // given
        val maestroCommand = MaestroCommand(SetLocationCommand("12.5266", "78.2150", "Set Location to Test Laboratory"))

        // when
        val description = maestroCommand.description()

        // then
        assertThat(description)
            .isEqualTo("Set Location to Test Laboratory")
    }

    @Test
    fun `description (negative coordinates)`() {
        // given
        val maestroCommand = MaestroCommand(SetLocationCommand("-12.5266", "-78.2150", "Set location with negative coordinates"))

        // when
        val description = maestroCommand.description()

        // then
        assertThat(description)
            .isEqualTo("Set location with negative coordinates")
    }

    @Test
    fun `toString (no commands)`() {
        // given
        val maestroCommand = MaestroCommand(null)

        // when
        val toString = maestroCommand.toString()

        // then
        assertThat(toString).isEqualTo("MaestroCommand()")
    }

    @Test
    fun `toString (at least one command)`() {
        // given
        val command = BackPressCommand()
        val maestroCommand = MaestroCommand(command)

        // when
        val toString = maestroCommand.toString()

        // then
        assertThat(toString).isEqualTo("MaestroCommand(backPressCommand=$command)")
    }
}
