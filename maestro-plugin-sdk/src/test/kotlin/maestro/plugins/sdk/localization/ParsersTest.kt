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

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * Unit tests for the ADB shell output parsers used by [LocalizationClient].
 *
 * Kept behaviour-oriented: assert on the parsed shape rather than internal
 * regex details, so parser refactors don't invalidate the suite as long as
 * they produce the same output for real shell fixtures.
 */
class ParsersTest {

    // ── parseDumpsysPackage ───────────────────────────────────────────────────

    @Test
    fun `parseDumpsysPackage extracts version fields from typical dumpsys output`() {
        val output = """
            Packages:
              Package [com.amazon.firetv.l10n] (abc123):
                userId=10123
                pkg=Package{deadbeef com.amazon.firetv.l10n}
                versionCode=1 minSdk=24 targetSdk=34
                versionName=1.0
                usesOptionalLibraries:
        """.trimIndent()

        val result = parseDumpsysPackage(output)
        assertThat(result).isNotNull()
        assertThat(result!!.versionName).isEqualTo("1.0")
        assertThat(result.versionCode).isEqualTo(1L)
    }

    @Test
    fun `parseDumpsysPackage returns null for uninstalled package`() {
        val output = "Unable to find package: com.amazon.firetv.l10n"
        assertThat(parseDumpsysPackage(output)).isNull()
    }

    @Test
    fun `parseDumpsysPackage returns null for empty output`() {
        assertThat(parseDumpsysPackage("")).isNull()
        assertThat(parseDumpsysPackage("   ")).isNull()
    }

    @Test
    fun `parseDumpsysPackage returns null when neither versionCode nor versionName is present`() {
        // Malformed output that has no version fields at all — treat as
        // "not installed" and let the caller reinstall.
        val output = "some garbage output with no version info"
        assertThat(parseDumpsysPackage(output)).isNull()
    }

    @Test
    fun `parseDumpsysPackage handles multi-digit version codes`() {
        val output = "    versionCode=12345 minSdk=24\n    versionName=2.5.7"
        val result = parseDumpsysPackage(output)
        assertThat(result?.versionCode).isEqualTo(12345L)
        assertThat(result?.versionName).isEqualTo("2.5.7")
    }

    @Test
    fun `parseDumpsysPackage returns partial data when only versionCode is present`() {
        val output = "    versionCode=1 minSdk=24"
        val result = parseDumpsysPackage(output)
        assertThat(result).isNotNull()
        assertThat(result?.versionCode).isEqualTo(1L)
        assertThat(result?.versionName).isNull()
    }

    // ── parseInstrumentationOutput ────────────────────────────────────────────

    @Test
    fun `parseInstrumentationOutput extracts key-value pairs from real extractor output`() {
        // Verbatim shape observed from `am instrument -w` against the extractor
        // (see design doc for the field set; this is the ground-truth format).
        val stdout = """
            INSTRUMENTATION_RESULT: cacheHits=0
            INSTRUMENTATION_RESULT: cacheMisses=1
            INSTRUMENTATION_RESULT: cacheShortCircuit=false
            INSTRUMENTATION_RESULT: deviceFingerprint=Vendor/product/device:14/BUILD14/1125N:user/release-keys
            INSTRUMENTATION_RESULT: extractorVersion=1.0
            INSTRUMENTATION_RESULT: file=/storage/emulated/0/Android/data/com.amazon.firetv.l10n/files/localized_strings_fr-CA_subset.json
            INSTRUMENTATION_RESULT: generatedAt=2026-08-11T02:01:48Z
            INSTRUMENTATION_RESULT: keys=216
            INSTRUMENTATION_RESULT: ms=93
            INSTRUMENTATION_RESULT: pkgsFailed=0
            INSTRUMENTATION_RESULT: pkgsScanned=1
            INSTRUMENTATION_RESULT: pkgsWithStrings=1
            INSTRUMENTATION_RESULT: schemaVersion=1
            INSTRUMENTATION_RESULT: sourceLocale=en
            INSTRUMENTATION_RESULT: targetLocale=fr-CA
            INSTRUMENTATION_CODE: -1
        """.trimIndent()

        val parsed = parseInstrumentationOutput(stdout)
        assertThat(parsed.success).isTrue()
        assertThat(parsed.results["file"])
            .isEqualTo("/storage/emulated/0/Android/data/com.amazon.firetv.l10n/files/localized_strings_fr-CA_subset.json")
        assertThat(parsed.results["keys"]).isEqualTo("216")
        assertThat(parsed.results["sourceLocale"]).isEqualTo("en")
        assertThat(parsed.results["targetLocale"]).isEqualTo("fr-CA")
    }

    @Test
    fun `parseInstrumentationOutput reports failure for non-negative INSTRUMENTATION_CODE`() {
        val stdout = """
            INSTRUMENTATION_RESULT: error=missing_locale
            INSTRUMENTATION_CODE: 0
        """.trimIndent()
        val parsed = parseInstrumentationOutput(stdout)
        assertThat(parsed.success).isFalse()
        assertThat(parsed.results["error"]).isEqualTo("missing_locale")
    }

    @Test
    fun `parseInstrumentationOutput reports failure when no INSTRUMENTATION_CODE line appears`() {
        val stdout = "INSTRUMENTATION_RESULT: keys=100"
        val parsed = parseInstrumentationOutput(stdout)
        assertThat(parsed.success).isFalse()
        assertThat(parsed.results["keys"]).isEqualTo("100")
    }

    @Test
    fun `parseInstrumentationOutput ignores non-instrumentation lines`() {
        val stdout = """
            random adb noise line
            INSTRUMENTATION_RESULT: keys=5
            some warning from the runtime
            INSTRUMENTATION_CODE: -1
        """.trimIndent()
        val parsed = parseInstrumentationOutput(stdout)
        assertThat(parsed.success).isTrue()
        assertThat(parsed.results).hasSize(1)
        assertThat(parsed.results["keys"]).isEqualTo("5")
    }

    @Test
    fun `parseInstrumentationOutput handles values containing equals signs`() {
        // The extractor's deviceFingerprint contains commas and colons, but a
        // future field might contain '=' (e.g. an encoded JSON blob). Split
        // only on the first '='.
        val stdout = """
            INSTRUMENTATION_RESULT: extra=key=value=with=equals
            INSTRUMENTATION_CODE: -1
        """.trimIndent()
        val parsed = parseInstrumentationOutput(stdout)
        assertThat(parsed.results["extra"]).isEqualTo("key=value=with=equals")
    }

    @Test
    fun `parseInstrumentationOutput handles empty stdout`() {
        val parsed = parseInstrumentationOutput("")
        assertThat(parsed.success).isFalse()
        assertThat(parsed.results).isEmpty()
    }

    @Test
    fun `parseInstrumentationOutput ignores malformed result lines with no equals sign`() {
        val stdout = """
            INSTRUMENTATION_RESULT: no_equals_here
            INSTRUMENTATION_RESULT: real_key=real_value
            INSTRUMENTATION_CODE: -1
        """.trimIndent()
        val parsed = parseInstrumentationOutput(stdout)
        assertThat(parsed.results).hasSize(1)
        assertThat(parsed.results["real_key"]).isEqualTo("real_value")
    }
}
