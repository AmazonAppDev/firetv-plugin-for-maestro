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

package maestro.plugins

import maestro.Driver

/**
 * Supported platform types for plugin command execution.
 * Centralizes the driver-to-platform mapping so string matching
 * happens in exactly one place.
 */
enum class PlatformType(
    /** How messages for flow authors name the platform. */
    val displayName: String,
) {
    ANDROID("Fire OS / Android"),
    VEGA("Vega"),
    WEB("the web"),
    IOS("iOS");

    companion object {
        /**
         * Resolves the platform type from the active driver.
         * Throws if the driver is not recognized — this should never happen
         * in practice since Maestro won't create a session with an unknown driver.
         */
        fun resolve(driver: Driver): PlatformType = when (driver::class.simpleName) {
            "AndroidDriver", "FireOSDriver" -> ANDROID
            "VegaDriver" -> VEGA
            "CdpWebDriver", "WebDriver" -> WEB
            "IOSDriver" -> IOS
            else -> throw UnsupportedOperationException(
                "Unsupported platform: '${driver::class.simpleName}'. " +
                "Supported: ${values().joinToString()}"
            )
        }
    }
}
