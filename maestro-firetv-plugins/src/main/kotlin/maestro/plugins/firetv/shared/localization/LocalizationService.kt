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

package maestro.plugins.firetv.shared.localization

/**
 * Pure, stateless translator that turns a source-locale query into a [Regex]
 * that matches the equivalent text in a target locale.
 *
 * Summary:
 *   - Direction 1: query-as-regex vs. source keys.
 *   - Direction 2: source-key-as-regex vs. query.
 *   - Both directions retry against whitespace-collapsed forms when the raw
 *     match misses, so `"Add to Watchlist"` also finds `"Add to\nWatchlist"`
 *     (and vice versa).
 *   - The query itself is always included as an alternation branch so the
 *     result still matches on-device text that renders in the source locale
 *   - Multi-value alternation, case-insensitive by default.
 */

public object LocalizationService {

    /**
     * Resolve [query] against [map] and return a [Regex] usable for on-device
     * text matching.
     *
     * @param map source-key → target-value(s) translation map.
     * @param query text authored against the source locale.
     * @param ignoreCase whether the returned regex (and internal matching)
     *   ignores case. Default `true`
     */
    public fun translate(
        map: Map<String, List<String>>,
        query: String,
        ignoreCase: Boolean = true,
    ): Regex {
        val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        val matches = LinkedHashSet<String>()

        // Direction 1: user query (as regex) matched against source keys.
        // Retries against the whitespace-collapsed key when the raw match misses
        val queryRegex: Regex? = runCatching { Regex(query, options) }.getOrNull()
        if (queryRegex != null) {
            for ((sourceKey, targetValues) in map) {
                val hit = queryRegex.matchEntire(sourceKey) != null ||
                    queryRegex.matchEntire(collapseWhitespace(sourceKey)) != null
                if (hit) {
                    for (targetValue in targetValues) {
                        matches += convertTargetToRegex(targetValue)
                    }
                }
            }
        }

        // Direction 2: source-key-as-regex vs. query. Tries the raw key first;
        // if it misses and whitespace normalization would change either side,
        // retries against collapsed forms
        val queryCollapsed = collapseWhitespace(query)
        for ((sourceKey, targetValues) in map) {
            val rawHit = compileKeyAsRegex(sourceKey, options).matchEntireCapturing(query)
            val hit = rawHit ?: run {
                val keyCollapsed = collapseWhitespace(sourceKey)
                if (keyCollapsed == sourceKey && queryCollapsed == query) return@run null
                compileKeyAsRegex(keyCollapsed, options).matchEntireCapturing(queryCollapsed)
            } ?: continue

            for (targetValue in targetValues) {
                matches += substituteTarget(targetValue, hit.captures, hit.indexPerGroup)
            }
        }

        // Always include the query itself so the result still matches on-device
        // text rendered in the source locale (eg: keys missing from mapping file). 
        // A malformed query regex falls back to an escaped literal so
        // we never propagate a PatternSyntaxException to the caller.
        matches += if (queryRegex != null) query else Regex.escape(query)
        return Regex("(${matches.joinToString("|")})", options)
    }

    // ── Placeholder tokenization ──────────────────────────────────────────────

    /**
     * Matches Java/Android format-string placeholders and `<br>` variants.
     * Order matters within alternation: longer/more-specific patterns first.
     */
    private val PLACEHOLDER = Regex(
        """<br\s*/?>|%%|%(\d+)\$(\.?\d*[sdcfb])|%(\.?\d*[sdcfb])"""
    )

    /**
     * Walks [text] token-by-token, emitting a rebuilt string. Non-placeholder
     * runs are regex-escaped; `%%` becomes `%`; `<br…>` becomes `\s*`; and
     * placeholders are handed to [onPlaceholder] which returns the fragment
     * to splice in. The placeholder's positional index (or `null`) and its
     * type spec (e.g. `"s"`, `"1$d"`, `".2f"`) are passed through.
     */
    private inline fun rewriteWithPlaceholders(
        text: String,
        onPlaceholder: (positional: Int?, spec: String) -> String,
    ): String = buildString {
        var cursor = 0
        for (match in PLACEHOLDER.findAll(text)) {
            if (match.range.first > cursor) {
                append(Regex.escape(text.substring(cursor, match.range.first)))
            }
            val token = match.value
            when {
                token == "%%" -> append("%")
                token.startsWith("<br") -> append("""\s*""")
                else -> {
                    val positional = match.groupValues[1].takeIf { it.isNotEmpty() }?.toInt()
                    val spec = match.groupValues[2].ifEmpty { match.groupValues[3] }
                    append(onPlaceholder(positional, spec))
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(Regex.escape(text.substring(cursor)))
        }
    }

    private data class KeyRegex(
        val regex: Regex,
        /** For each capture group (1-based), the positional index it
         *  corresponds to (1-based), or null for bare (non-positional). */
        val indexPerGroup: List<Int?>,
    ) {
        /** Match [input] end-to-end and return the captures alongside the
         *  positional-index metadata, or `null` on miss. */
        fun matchEntireCapturing(input: String): KeyMatch? {
            val m = regex.matchEntire(input) ?: return null
            return KeyMatch(m.groupValues.drop(1), indexPerGroup)
        }
    }

    private data class KeyMatch(val captures: List<String>, val indexPerGroup: List<Int?>)

    /** Collapses runs of whitespace to a single space and trims ends. */
    private val WHITESPACE_RUN = Regex("""\p{IsWhite_Space}+""")
    private fun collapseWhitespace(text: String): String =
        WHITESPACE_RUN.replace(text, " ").trim()

    /** Converts a source key into a regex that matches a substituted query,
     *  capturing placeholder values. Tracks positional index per capture. */
    private fun compileKeyAsRegex(key: String, options: Set<RegexOption>): KeyRegex {
        val indexes = mutableListOf<Int?>()
        val pattern = rewriteWithPlaceholders(key) { positional, spec ->
            indexes += positional
            sourceCapture(spec)
        }
        return KeyRegex(Regex(pattern, options), indexes)
    }

    /** Converts a target value into a regex-safe alternation branch. Placeholders
     *  become non-capturing wildcards (`%d` → `\d+`, `%s` → `.*`, etc.). */
    private fun convertTargetToRegex(value: String): String =
        rewriteWithPlaceholders(value) { _, spec -> targetWildcard(spec) }

    /** Substitutes placeholders in a target template using captures from the
     *  source key match. Positional refs (`%N$type`) index into [captures] at
     *  N-1; bare refs consume in encounter order. If a positional index is
     *  out of range, falls back to the type-appropriate wildcard. */
    private fun substituteTarget(
        template: String,
        captures: List<String>,
        sourceIndexes: List<Int?>,
    ): String {
        // Map "positional index → captured value" from source indexes.
        // Bare source captures (index=null) get sequential 1-based positions.
        val byPosition = mutableMapOf<Int, String>()
        var nextBarePos = 1
        for ((i, sourceIdx) in sourceIndexes.withIndex()) {
            val pos = sourceIdx ?: nextBarePos.also { nextBarePos++ }
            byPosition.putIfAbsent(pos, captures.getOrNull(i) ?: "")
        }
        var nextBareTargetPos = 1

        return rewriteWithPlaceholders(template) { positional, spec ->
            val pos = positional ?: nextBareTargetPos.also { nextBareTargetPos++ }
            val captured = byPosition[pos]
            if (captured != null) Regex.escape(captured) else targetWildcard(spec)
        }
    }

    /** Regex fragment (with capture group) for a source-side placeholder.
     *  `%s` uses a reluctant capture so a source key with multiple `%s`
     *  splits captures at the earliest possible boundary — e.g. key
     *  `"%s and %s"` matched against `"foo and bar and baz"` binds group 1
     *  to `"foo"` (not the greedy `"foo and bar"`). */
    private fun sourceCapture(spec: String): String = when {
        spec.endsWith("s") -> "(.*?)"
        spec.endsWith("d") -> """(\d+)"""
        spec.endsWith("c") -> "(.)"
        spec.endsWith("b") -> "(true|false)"
        spec.endsWith("f") -> """(-?\d+(?:[.,]\d+)?)"""
        else -> "(.*?)" // unknown → permissive, reluctant
    }

    /** Regex fragment (non-capturing) for a target-side placeholder or a
     *  substitution fallback. Multi-token alternations are wrapped in a
     *  non-capturing group so `|` doesn't bind past the intended fragment
     *  when spliced into a larger pattern. */
    private fun targetWildcard(spec: String): String = when {
        spec.endsWith("s") -> ".*"
        spec.endsWith("d") -> """\d+"""
        spec.endsWith("c") -> "."
        spec.endsWith("b") -> "(?:true|false)"
        spec.endsWith("f") -> """-?\d+(?:[.,]\d+)?"""
        else -> ".*"
    }
}
