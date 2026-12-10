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

package maestro.plugins.sdk.apps.vega

import maestro.Maestro
import maestro.plugins.sdk.apps.AppsClient

/**
 * Vega apps client — implements vega specific app interactions
 *
 * `getForegroundApp()` returns the manifest component id of the app that is BOTH `state: FOREGROUND`
 * AND `type: I`. The `type: I` filter is **load-bearing**: background services (e.g.
 * system services) also carry `state: FOREGROUND` on Vega, so without this filter
 * `assertActivity` calls could false-positive on a service id. `type: I` = Instance (user-facing
 * UI app with a window); `type: S` = Service (background daemon, no UI).
 */
class VegaAppsClient internal constructor(
    maestro: Maestro,
) : AppsClient(maestro) {

    private companion object {
        // Matches "InstId: N, id: <c>, state: FOREGROUND, type: I, ..." — capture group 1 is the component id.
        // The `type: I` filter is load-bearing: background services (type: S) also carry state: FOREGROUND.
        val FOREGROUND_UI_REGEX = """InstId:\s*\d+,\s*id:\s*([a-zA-Z0-9._]+),\s*state:\s*FOREGROUND,\s*type:\s*I\b""".toRegex()
    }

    override fun getForegroundApp(): String? {
        val output = maestro.driver.shell("vlcm dump-state").trim()
        return output.lineSequence()
            .mapNotNull { line -> FOREGROUND_UI_REGEX.find(line)?.groupValues?.get(1) }
            .firstOrNull()
    }
}
