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
 * Package-private parsers for the ADB shell output that [LocalizationClient]
 * consumes when installing and invoking the on-device extractor APK.
 *
 * Exposed as top-level `internal` functions rather than methods on the client
 * so they can be unit-tested against text fixtures without spinning up a
 * device or mocking the whole client.
 */

/**
 * Represents the installed version of a package as reported by `dumpsys package`.
 * Both fields may be null when the package is not installed.
 */
internal data class InstalledPackage(
    val versionName: String?,
    val versionCode: Long?,
)

/**
 * Parses the relevant fields from `dumpsys package <pkg>` output. Returns null
 * when the package isn't installed (dumpsys prints "Unable to find package").
 *
 * The two fields we care about — `versionCode` and `versionName` — appear on
 * their own indented lines like `    versionCode=1 minSdk=…` and `    versionName=1.0`.
 */
internal fun parseDumpsysPackage(output: String): InstalledPackage? {
    if (output.contains("Unable to find package") || output.isBlank()) return null

    val versionCode = Regex("""versionCode=(\d+)""").find(output)?.groupValues?.get(1)?.toLongOrNull()
    val versionName = Regex("""versionName=(\S+)""").find(output)?.groupValues?.get(1)

    // If neither field appears, treat as "not installed" — malformed output
    // shouldn't crash the client; falling back to reinstall is safe.
    if (versionCode == null && versionName == null) return null
    return InstalledPackage(versionName = versionName, versionCode = versionCode)
}

/**
 * Extracts key/value pairs from `am instrument -w …` stdout.
 *
 * The extractor emits results as lines of the form:
 *
 *     INSTRUMENTATION_RESULT: key=value
 *
 * followed by a terminator:
 *
 *     INSTRUMENTATION_CODE: -1     (Activity.RESULT_OK — success)
 *     INSTRUMENTATION_CODE:  0     (RESULT_CANCELED — failure)
 *
 * Lines that don't match either shape are ignored (adb noise, stderr, etc.).
 * Returns a pair of (result-map, success-boolean). Values are trimmed but
 * otherwise passed through unchanged so callers can parse them per-key
 * (e.g. `keys=216` → Int, `generatedAt=…` → Instant).
 */
internal data class InstrumentationOutput(
    val results: Map<String, String>,
    val success: Boolean,
)

internal fun parseInstrumentationOutput(stdout: String): InstrumentationOutput {
    val results = mutableMapOf<String, String>()
    var success = false

    for (rawLine in stdout.lineSequence()) {
        val line = rawLine.trim()
        when {
            line.startsWith("INSTRUMENTATION_RESULT:") -> {
                val body = line.removePrefix("INSTRUMENTATION_RESULT:").trim()
                val eq = body.indexOf('=')
                if (eq > 0) {
                    val key = body.substring(0, eq).trim()
                    val value = body.substring(eq + 1).trim()
                    results[key] = value
                }
            }
            line.startsWith("INSTRUMENTATION_CODE:") -> {
                val code = line.removePrefix("INSTRUMENTATION_CODE:").trim()
                // Activity.RESULT_OK = -1
                success = code == "-1"
            }
        }
    }
    return InstrumentationOutput(results = results, success = success)
}
