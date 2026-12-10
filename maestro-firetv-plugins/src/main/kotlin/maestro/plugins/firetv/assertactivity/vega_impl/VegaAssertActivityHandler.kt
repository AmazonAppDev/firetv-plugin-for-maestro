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

package maestro.plugins.firetv.assertactivity.vega_impl

import maestro.plugins.firetv.assertactivity.AssertActivityData
import maestro.plugins.firetv.shared.ActivityUtils
import maestro.MaestroException
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.utils.MaestroTimer

class VegaAssertActivityHandler : PlatformHandler<AssertActivityData> {

    override fun execute(commandData: AssertActivityData, context: PluginExecutionContext): Boolean {
        val expected = commandData.expected
        val pattern = if (commandData.regex) expected.toRegex() else null

        val result = MaestroTimer.retryUntilTrue(commandData.timeout, 100) {
            val visibleApps = ActivityUtils.getVegaVisibleApps(context)
            visibleApps.any { app ->
                if (pattern != null) pattern.matches(app) else app == expected
            }
        }

        commandData.output?.let { outputKey ->
            context.jsEngine.putEnv(outputKey, result.toString())
        }

        if (result) return false

        val visibleApps = ActivityUtils.getVegaVisibleApps(context)
        throw MaestroException.AssertionFailure(
            "Expected '$expected' not found in visible apps: $visibleApps",
            context.maestro.viewHierarchy().root,
            "Expected '$expected' not found in visible apps: $visibleApps"
        )
    }
}
