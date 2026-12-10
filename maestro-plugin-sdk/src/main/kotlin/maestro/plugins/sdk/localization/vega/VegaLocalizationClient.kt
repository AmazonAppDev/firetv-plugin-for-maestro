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

package maestro.plugins.sdk.localization.vega

import maestro.Maestro
import maestro.plugins.sdk.localization.LocalizationClient

/**
 * Vega localization client.
 *
 * Reads the device locale from Vega's device config. Translation maps are not available on Vega
 * (the extractor is an Android APK), so the base client's empty map and no-op cache apply and
 * callers fall back to the source text.
 */
class VegaLocalizationClient internal constructor(
    maestro: Maestro,
) : LocalizationClient(maestro) {

    private companion object {
        /** Vega device-config key holding the system locale. */
        const val LOCALE_KEY = "com.amazon.devconf/system/configuration/locale"

        /** `vdcm get` echoes `'<key>' = '<value>'`; capture group 1 is the value. */
        val VALUE_PATTERN = Regex("=\\s*'([^']*)'")
    }

    override fun getDeviceLocale(): String {
        val raw = maestro.driver.shell("vdcm get $LOCALE_KEY").trim()
        val locale = VALUE_PATTERN.find(raw)?.groupValues?.get(1)
        if (!locale.isNullOrBlank()) return locale
        error("Could not read device locale — vdcm returned no parseable value for $LOCALE_KEY. Raw output:\n$raw")
    }
}
