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

package maestro.plugins.sdk.webcontent

import maestro.Maestro

/** Implementation of [WebContentClientInterface]: resolves the profile file for the active device and installs the result on its driver. */
class WebContentClient internal constructor(
    private val maestro: Maestro,
) : WebContentClientInterface {

    override fun configure(profilePath: String?) {
        val driver = maestro.driver
        val config = profilePath?.let { path ->
            WebContentConfigParser.resolve(path, driver.osVersion.orEmpty()) { driver.shell("getprop ro.product.name").trim() }
        }
        driver.configureWebContent(config)
    }
}
