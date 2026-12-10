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

package maestro.plugins.firetv.assertactivity.android_impl

import maestro.plugins.firetv.assertactivity.AssertActivityData
import maestro.plugins.firetv.shared.ActivityUtils
import maestro.MaestroException
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.utils.MaestroTimer

class AndroidAssertActivityHandler : PlatformHandler<AssertActivityData> {

    override fun execute(commandData: AssertActivityData, context: PluginExecutionContext): Boolean {
        val expected = commandData.expected
        val pattern = if (commandData.regex) expected.toRegex() else null

        val result = MaestroTimer.retryUntilTrue(commandData.timeout, 100) {
            val activity = ActivityUtils.getAndroidActivity(context)
            activity?.let {
                if (pattern != null) pattern.matches(it) else it == expected
            } ?: false
        }

        commandData.output?.let { outputKey ->
            context.jsEngine.putEnv(outputKey, result.toString())
        }

        if (result) return false

        val currentActivity = ActivityUtils.getAndroidActivity(context) ?: "unknown"
        throw MaestroException.AssertionFailure(
            "Found activity $currentActivity but expected $expected",
            context.maestro.viewHierarchy().root,
            "Found activity $currentActivity but expected $expected"
        )
    }
}
