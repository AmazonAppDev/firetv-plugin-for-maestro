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

package maestro.plugins.firetv.shared

import maestro.plugins.PluginExecutionContext

/**
 * Android/FireOS helper to determine whether an app/package is installed on the device.
 *
 * Uses `pm list packages`, which lists package identifiers. Detection is an exact match against
 * the parsed IDs (exact match avoids substring false positives, e.g. `com.foo` matching `com.foobar`).
 *
 * Some Appstore apps (e.g. the Silk browser) are preinstalled as a system-partition stub that
 * `pm` lists like any other package, but launching it only shows an "install from the Appstore" dialog.
 * A stub therefore counts as not installed.
 *
 * Vega has no `pm` and is handled separately in [VegaAppInstallUtils].
 */
object AndroidAppInstallUtils {

    /**
     * Returns true if [appId] is installed on Android/FireOS and is not a stub.
     * `pm list packages --user 0 <pkg>` emits lines of the form `package:<name>`.
     */
    fun isAndroidAppInstalled(context: PluginExecutionContext, appId: String): Boolean {
        val output = context.maestro.driver.shell("$ANDROID_LIST_PACKAGES_CMD $appId").trim()
        val listed = output.lineSequence()
            .map { it.trim().split(":") }
            .filter { it.size == 2 }
            .map { it[1] }
            .any { it == appId }
        return listed && !isStubApp(context, appId)
    }

    /**
     * FireOS stubs declare a MAIN activity in [SYSTEM_PARTITION_STUB_CATEGORY]; the full app does not.
     * Same stub check the app store client performs.
     * `--brief` output lists each match as an indented `<pkg>/<activity>` line.
     */
    private fun isStubApp(context: PluginExecutionContext, appId: String): Boolean {
        val output = context.maestro.driver.shell("$ANDROID_QUERY_STUB_ACTIVITIES_CMD $appId")
        return output.lineSequence().any { it.trim().startsWith("$appId/") }
    }

    private const val ANDROID_LIST_PACKAGES_CMD = "pm list packages --user 0"
    private const val SYSTEM_PARTITION_STUB_CATEGORY = "com.amazon.device.category.system_partition_stub"
    private const val ANDROID_QUERY_STUB_ACTIVITIES_CMD =
        "cmd package query-activities --brief --user 0 -a android.intent.action.MAIN -c $SYSTEM_PARTITION_STUB_CATEGORY"
}
