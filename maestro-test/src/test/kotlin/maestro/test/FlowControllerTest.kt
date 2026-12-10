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

package maestro.test

import maestro.js.JsEngine
import maestro.orchestra.FlowController
import kotlinx.coroutines.channels.Channel

class FlowControllerTest : FlowController {
    private var _isPaused = false
    private val pauseChannel = Channel<Unit>()
    private val resumeChannel = Channel<Unit>()

    override suspend fun waitIfPaused() {
        if (_isPaused) {
            // Wait for resume signal
            resumeChannel.receive()
        }
    }

    override fun pause() {
        _isPaused = true
        pauseChannel.trySend(Unit)
    }

    override fun resume() {
        _isPaused = false
        resumeChannel.trySend(Unit)
    }

    override val isPaused: Boolean get() = _isPaused

    // Test helper methods
    suspend fun waitForPause() {
        pauseChannel.receive()
    }

    suspend fun waitForResume() {
        resumeChannel.receive()
    }
} 