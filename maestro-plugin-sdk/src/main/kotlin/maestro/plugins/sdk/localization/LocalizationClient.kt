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

package maestro.plugins.sdk.localization

import maestro.Maestro
import org.slf4j.LoggerFactory

/**
 * Base localization client, used as-is on platforms without localization support (e.g. web after
 * `switchTo`, iOS).
 *
 * Localization-aware plugins (assertVisible, extendedWaitUntil, navigateTo, ...) consult the
 * translation map on every platform, so the defaults here return an empty map (selectors are used
 * as written) and there is no device locale to read. Platform clients override what they support.
 */
open class LocalizationClient internal constructor(
    protected val maestro: Maestro,
) : LocalizationClientInterface {

    protected val logger = LoggerFactory.getLogger(this::class.java)

    override fun getTranslationMap(
        targetLocale: String?,
        sourceLocale: String,
    ): Map<String, List<String>> = emptyMap()

    override fun getDeviceLocale(): String =
        throw UnsupportedOperationException("Device locale is not available on ${maestro.driver::class.simpleName}")

    override fun clearCache() = Unit
}
