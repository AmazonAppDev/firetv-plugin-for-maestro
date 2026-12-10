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

package maestro.plugins.firetv.assertappinstalled.android_impl

import maestro.plugins.firetv.assertappinstalled.AssertAppInstalledData
import maestro.plugins.firetv.shared.AndroidAppInstallUtils
import maestro.MaestroException
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.utils.MaestroTimer

class AndroidAssertAppInstalledHandler : PlatformHandler<AssertAppInstalledData> {

    override fun execute(commandData: AssertAppInstalledData, context: PluginExecutionContext): Boolean {
        val appId = commandData.appId

        val result = MaestroTimer.retryUntilTrue(commandData.timeout, POLL_INTERVAL_MS) {
            AndroidAppInstallUtils.isAndroidAppInstalled(context, appId)
        }

        commandData.output?.let { outputKey ->
            context.jsEngine.putEnv(outputKey, result.toString())
        }

        if (result) return false

        throw MaestroException.AssertionFailure(
            "App $appId is not installed",
            context.maestro.viewHierarchy().root,
            "App $appId is not installed"
        )
    }

    companion object {
        private const val POLL_INTERVAL_MS = 100L
    }
}
