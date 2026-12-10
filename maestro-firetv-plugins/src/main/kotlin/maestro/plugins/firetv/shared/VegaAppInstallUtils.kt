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
 * Vega helper to determine whether an app/package is installed on the device.
 *
 * Vega has no `pm`, so it uses `vpm list packages`, which lists package identifiers. Detection is an
 * exact match against the parsed IDs (exact match avoids substring false positives, e.g. `com.foo`
 * matching `com.foobar`).
 *
 * Android/FireOS is handled separately in [AndroidAppInstallUtils].
 */
object VegaAppInstallUtils {

    /**
     * Returns true if [appId] is installed on Vega.
     * `vpm list packages` emits a `package ids:` header followed by tab-indented package IDs, one per line.
     */
    fun isVegaAppInstalled(context: PluginExecutionContext, appId: String): Boolean {
        val output = context.maestro.driver.shell(VEGA_LIST_PACKAGES_CMD, false).trim()
        if (isVegaCliError(output)) return false
        return output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it != VEGA_PACKAGES_HEADER }
            .any { it == appId }
    }

    /**
     * Returns true if the Vega CLI output indicates a command failure.
     * Vega CLIs return exit 0 even on failure, so errors must be detected from output text.
     * Only the status lines *before* the `package ids:` header are inspected — the package IDs
     * themselves can contain "error" (e.g. `com.amazon.errorreporter`) and must not trip detection.
     * Excludes "no error" / "status ok" to avoid false positives on informational output.
     */
    private fun isVegaCliError(output: String): Boolean {
        val status = output.lineSequence()
            .takeWhile { it.trim().lowercase() != VEGA_PACKAGES_HEADER }
            .joinToString("\n")
            .lowercase()
        return status.contains("status failed") ||
            status.contains("ret: 1") ||
            (status.contains("error") && !status.contains("no error") && !status.contains("status ok"))
    }

    private const val VEGA_LIST_PACKAGES_CMD = "vpm list packages"
    private const val VEGA_PACKAGES_HEADER = "package ids:"
}
