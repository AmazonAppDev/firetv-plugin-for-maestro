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

package maestro.test.drivers

import maestro.utils.MaestroTimer

class FakeTimer {

    private val events = mutableListOf<Event>()

    fun timer(): (MaestroTimer.Reason, Long) -> Unit {
        return { reason, time ->
            events.add(Event(reason, time))
        }
    }

    fun assertNoEvent(reason: MaestroTimer.Reason) {
        if (events.any { it.reason == reason }) {
            throw AssertionError("Timer event for $reason was not expected")
        }
    }

    private data class Event(
        val reason: MaestroTimer.Reason,
        val time: Long,
    )

}
