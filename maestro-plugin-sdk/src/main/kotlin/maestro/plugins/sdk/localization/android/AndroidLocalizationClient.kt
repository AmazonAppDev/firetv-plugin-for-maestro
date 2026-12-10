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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import maestro.Maestro
import maestro.plugins.sdk.localization.LocalizationClient
import maestro.plugins.sdk.localization.parseDumpsysPackage
import maestro.plugins.sdk.localization.parseInstrumentationOutput
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * Android/FireOS localization client.
 *
 * Fetches translation maps from a connected Fire TV device by:
 *   1. Installing (or upgrading) the on-device extractor APK, if needed.
 *   2. Invoking the extractor via `am instrument`.
 *   3. Reading the JSON result on device via `cat`.
 *   4. Deserializing it into `Map<String, List<String>>`.
 *
 * Results are cached in-memory keyed by (driverName, sourceLocale, targetLocale).
 * See [clearCache] for invalidation.
 * 
 */
class AndroidLocalizationClient internal constructor(
    maestro: Maestro,
) : LocalizationClient(maestro) {

    private val cache = ConcurrentHashMap<CacheKey, Map<String, List<String>>>()

    override fun getTranslationMap(
        targetLocale: String?,
        sourceLocale: String,
    ): Map<String, List<String>> {
        // Cache only successful, non-empty results so transient failures
        // (device hiccup, slow install) can self-heal on retry.
        val (key, fetched) = runCatching {
            // Re-read locale on every call so a mid-test locale change
            // auto-invalidates via the cache key. getprop is cheap (~sub-100ms).
            val resolvedTarget = targetLocale ?: getDeviceLocale()
            val key = CacheKey(maestro.driver.name(), sourceLocale, resolvedTarget)

            // Not using computeIfAbsent: it holds the per-key lock through a
            // multi-second shell/install and blocks retries on throw.
            cache[key]?.let { return it }

            key to fetch(sourceLocale, resolvedTarget)
        }
            .onFailure { logger.warn("Translation-map fetch failed; not caching", it) }
            .getOrNull()
            ?: return emptyMap()

        if (fetched.isEmpty()) return fetched
        cache[key] = fetched
        return fetched
    }

    override fun clearCache() {
        cache.clear()
    }

    // ── One-shot fetch: install-gate → invoke → read → deserialize ────────────

    /**
     * Extractor envelope: `{"meta": {...}, "map": {...}}`. Only `map` is used;
     * `meta` is dropped via `ignoreUnknown`.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class ExtractorResult(
        val map: Map<String, List<String>> = emptyMap(),
    )

    private fun fetch(sourceLocale: String, targetLocale: String): Map<String, List<String>> {
        ensureExtractorInstalled()
        val (remoteJsonPath, schemaVersion) = invokeExtractor(sourceLocale, targetLocale)
        // Newer schema than we know about → warn and try anyway
        if (schemaVersion != null && schemaVersion > SUPPORTED_SCHEMA_VERSION) {
            logger.warn(
                "Extractor schemaVersion=$schemaVersion is newer than supported " +
                    "$SUPPORTED_SCHEMA_VERSION; attempting to parse anyway. Upgrade " +
                    "the framework if fetch fails."
            )
        }
        val json = maestro.driver.shell("cat $remoteJsonPath").trim()
        if (json.isBlank()) error("Extractor JSON was empty at $remoteJsonPath")
        return jsonMapper.readValue<ExtractorResult>(json).map
    }

    // ── Install-gate ──────────────────────────────────────────────────────────

    private fun ensureExtractorInstalled() {
        val dumpsys = maestro.driver.shell("dumpsys package $EXTRACTOR_PACKAGE").trim()
        val installed = parseDumpsysPackage(dumpsys)
        val installedCode = installed?.versionCode
        if (installedCode != null && installedCode >= MIN_EXTRACTOR_VERSION_CODE) {
            logger.debug(
                "Extractor $EXTRACTOR_PACKAGE versionCode=$installedCode already " +
                    "meets minimum $MIN_EXTRACTOR_VERSION_CODE"
            )
            return
        }
        logger.info(
            "Installing extractor $EXTRACTOR_PACKAGE " +
                "(installed=${installedCode ?: "none"}, minRequired=$MIN_EXTRACTOR_VERSION_CODE)"
        )
        val apkTempFile = extractApkResourceToTempFile()
        try {
            val ok = maestro.driver.installApp(apkTempFile)
            if (!ok) error("driver.installApp() returned false for $EXTRACTOR_PACKAGE")
        } finally {
            apkTempFile.delete()
        }
    }

    private fun extractApkResourceToTempFile(): File {
        val stream = javaClass.getResourceAsStream(EXTRACTOR_APK_RESOURCE_PATH)
            ?: error("Extractor APK missing from classpath: $EXTRACTOR_APK_RESOURCE_PATH")
        val tempFile = Files.createTempFile("localization-extractor-", ".apk").toFile()
        stream.use { input -> tempFile.outputStream().use { input.copyTo(it) } }
        return tempFile
    }

    // ── Invocation ────────────────────────────────────────────────────────────

    /** File path on device + optional schemaVersion reported by the extractor. */
    private data class InvocationResult(val file: String, val schemaVersion: Int?)

    private fun invokeExtractor(sourceLocale: String, targetLocale: String): InvocationResult {
        val cmd = buildString {
            append("am instrument -w ")
            append("-e sourceLocale $sourceLocale ")
            append("-e targetLocale $targetLocale ")
            append("$EXTRACTOR_PACKAGE/$EXTRACTOR_RUNNER_CLASS")
        }
        val stdout = maestro.driver.shell(cmd).trim()
        val parsed = parseInstrumentationOutput(stdout)
        if (!parsed.success) {
            error(
                "Extractor invocation failed (INSTRUMENTATION_CODE != -1). " +
                    "Raw output:\n$stdout"
            )
        }
        val file = parsed.results["file"]
            ?: error("Extractor did not report a `file=…` result. Raw output:\n$stdout")
        val schema = parsed.results["schemaVersion"]?.toIntOrNull()
        return InvocationResult(file, schema)
    }

    // ── Device locale ─────────────────────────────────────────────────────────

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

    private data class CacheKey(
        val driverName: String,
        val sourceLocale: String,
        val targetLocale: String,
    )

    private companion object {
        private val jsonMapper = jacksonObjectMapper()

        /** Package name of the on-device extractor APK. */
        private const val EXTRACTOR_PACKAGE = "com.amazon.firetv.l10n"

        /** Fully-qualified class name of the extractor's instrumentation runner. */
        private const val EXTRACTOR_RUNNER_CLASS =
            "com.amazon.firetv.l10n.LocalizationExtractorInstrumentation"

        /**
         * Bump this when a fix in a newer APK becomes required by this client.
         */
        private const val MIN_EXTRACTOR_VERSION_CODE: Long = 1L

        /**
         * JSON schema version this client knows how to parse. Bump this
         * only when the parser is updated to handle a new schema.
         */
        private const val SUPPORTED_SCHEMA_VERSION: Int = 1

        /**
         * Classpath resource path for the extractor APK, discovered at runtime
         * through the shared classloader. The APK is not part of this
         * distribution: without it the translation map is empty and callers
         * match the source text as written.
         */
        private const val EXTRACTOR_APK_RESOURCE_PATH = "/apks/localization-extractor.apk"
    }
}
