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

import maestro.plugins.firetv.shared.localization.LocalizationService
import maestro.plugins.sdk.localization.LocalizationClientInterface
import maestro.orchestra.ElementSelector

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("maestro.plugins.firetv.shared.LocalizationUtils")

/**
 * Resolves [query] into a regex pattern that matches its target-locale
 * equivalent(s) on-device.
 *
 * The result is wrapped in `\p{IsWhite_Space}*(?:…)\p{IsWhite_Space}*` so that
 * when a downstream consumer anchors the match (e.g. `maestro.Filters.textMatches`
 * uses `Regex.matches`), stray whitespace at the ends of on-device text (e.g. a
 * trailing `\n` on a wrapped button label, or a NBSP `U+00A0` from French
 * typography) is absorbed. The wrapping is a no-op under unanchored
 * consumers such as `containsMatchIn`.
 *
 * When no translation map is available (non-FireOS drivers, transient
 * failures), returns [query] verbatim so user-supplied regex patterns keep working.
 */
internal fun resolveLocalizedQuery(
    localization: LocalizationClientInterface,
    query: String,
    sourceLocale: String = "en",
    ignoreCase: Boolean = true,
): String {
    val map = localization.getTranslationMap(sourceLocale = sourceLocale)
    val body = if (map.isEmpty()) {
        logger.debug("No translation map available; using \"$query\" verbatim")
        query
    } else {
        LocalizationService.translate(map, query, ignoreCase = ignoreCase).pattern
    }
    val pattern = """\p{IsWhite_Space}*(?:$body)\p{IsWhite_Space}*"""
    logger.debug("Localized \"$query\" → /$pattern/")
    return pattern
}

/**
 * Recursively translates all [textRegex] fields in [selector] and every nested
 * sub-selector: below, above, leftOf, rightOf, containsChild, containsDescendants,
 * childOf and the siblingOf anchor.
 *
 * Every nesting field must be recursed into, or English text inside the missed one
 * reaches the device untranslated and the assertion fails on a non-English build.
 *
 * Non-text fields (idRegex, index, size, traits, css, enabled, ...) pass through unchanged.
 */
internal fun translateSelector(
    selector: ElementSelector,
    localization: LocalizationClientInterface,
): ElementSelector {
    return selector.copy(
        textRegex = selector.textRegex?.let { resolveLocalizedQuery(localization, it) },
        below = selector.below?.let { translateSelector(it, localization) },
        above = selector.above?.let { translateSelector(it, localization) },
        leftOf = selector.leftOf?.let { translateSelector(it, localization) },
        rightOf = selector.rightOf?.let { translateSelector(it, localization) },
        containsChild = selector.containsChild?.let { translateSelector(it, localization) },
        containsDescendants = selector.containsDescendants?.map { translateSelector(it, localization) },
        childOf = selector.childOf?.let { translateSelector(it, localization) },
        siblingOf = selector.siblingOf?.let { it.copy(anchor = translateSelector(it.anchor, localization)) },
    )
}
