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

package maestro.cli.session

import maestro.Maestro
import maestro.orchestra.SessionController
import maestro.orchestra.workspace.WorkspaceExecutionPlanner

class MaestroSessionProvider(
    private val primaryMaestro: Maestro,
    private val primaryDeviceId: String,
    private val teamId: String?,
    private val isHeadless: Boolean,
    private val screenSize: String?,
    private val reinstallDriver: Boolean,
    private val executionPlan: WorkspaceExecutionPlanner.ExecutionPlan?,
) : SessionController {

    private val sessionsByDeviceId = mutableMapOf<String, MaestroSessionManager.SecondarySession>()
    private var activeMaestro: Maestro = primaryMaestro

    init {
        primaryMaestro.sessionController = this
    }

    override fun activeSession(): Maestro = activeMaestro

    override fun switchTo(deviceId: String): Boolean {
        if (deviceId == primaryDeviceId) {
            activeMaestro = primaryMaestro
            return true
        }

        sessionsByDeviceId[deviceId]?.let {
            activeMaestro = it.maestro
            return true
        }

        val session = MaestroSessionManager.createSecondarySession(
            host = null,
            port = null,
            driverHostPort = null,
            deviceId = deviceId,
            teamId = teamId,
            platform = null,
            isHeadless = isHeadless,
            screenSize = screenSize,
            reinstallDriver = reinstallDriver,
            executionPlan = executionPlan,
        )
        session.maestro.sessionController = this
        sessionsByDeviceId[deviceId] = session
        activeMaestro = session.maestro
        return true
    }
}
