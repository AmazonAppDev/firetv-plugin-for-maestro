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

/**
 * Produces translation maps for resolving source-locale text against
 * target-locale on-device text. Accessed via `context.pluginsdk.localization`.
 *
 * Typical usage — pair the map with the pure resolver:
 *
 *     val map = context.pluginsdk.localization.getTranslationMap(targetLocale = <deviceLocale>)
 *     val regex = LocalizationService.translate(map, userQuery)
 *
 * The map is produced from what installed packages already ship in their own
 * resources; the resolver (in `maestro-utils:localization`) is stateless
 * logic that turns a query + map into a regex.
 */
interface LocalizationClientInterface {

    /**
     * Returns the translation map for the connected device.
     *
     * Keys are source-locale strings (format placeholders like `%s` / `%1$d`
     * preserved verbatim); values are the list of target-locale forms
     * observed across all installed packages. Multiple values per key are
     * expected — different packages localize the same source string
     * differently — and the caller's resolver unions them.
     *
     * First call for a given (sourceLocale, targetLocale, device) tuple
     * triggers on-device work; subsequent calls hit an in-memory cache.
     * Only successful, non-empty results are cached — transient failures
     * return an empty map and self-heal on the next call.
     *
     * @param targetLocale device locale to resolve against, e.g. `"fr-CA"`.
     *   Defaults to `null`, in which case the current device locale is read.
     *   Most callers should leave this null. An explicit override is only needed
     *   when you want a locale other than what the device is set to.
     * @param sourceLocale locale the query is authored in. Defaults to `"en"`.
     */
    fun getTranslationMap(
        targetLocale: String? = null,
        sourceLocale: String = "en",
    ): Map<String, List<String>>

    /**
     * Reads the connected device's current system locale (e.g. `"en-US"`).
     * FireOS reads `persist.sys.locale`, falling back to `ro.product.locale`;
     * Vega reads the system locale via `vdcm`. Throws if no value is found.
     */
    fun getDeviceLocale(): String

    /**
     * Discards every cached translation map. Call when installed packages
     * change (install/uninstall, factory reset, system update) so the next
     * [getTranslationMap] re-scans on-device resources.
     *
     * Not needed for locale changes — the cache key already includes locale,
     * so [getTranslationMap] auto-misses under the new locale.
     */
    fun clearCache()
}
