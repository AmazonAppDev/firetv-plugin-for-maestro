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

package maestro.plugins.sdk.localization.android

import maestro.Maestro
import maestro.plugins.sdk.localization.LocalizationClient

/**
 * Android/FireOS localization client.
 *
 * Reads the device locale with `getprop`. Translation maps are not available: the on-device
 * localization extractor is not part of this distribution, so the base client's empty map and
 * no-op cache apply and callers match the source text as written (the same as on Vega).
 */
class AndroidLocalizationClient internal constructor(
    maestro: Maestro,
) : LocalizationClient(maestro) {

    /**
     * Reads the device's current locale via `getprop persist.sys.locale`.
     * Falls back to `ro.product.locale` if the persist value is empty (some
     * devices only populate the ro property before first-boot setup).
     */
    override fun getDeviceLocale(): String {
        val persist = maestro.driver.shell("getprop persist.sys.locale").trim()
        if (persist.isNotBlank()) return persist
        val ro = maestro.driver.shell("getprop ro.product.locale").trim()
        if (ro.isNotBlank()) return ro
        error("Could not read device locale — both persist.sys.locale and ro.product.locale are empty")
    }
}
