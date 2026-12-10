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

package maestro.plugins.sdk.webcontent

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinModule
import maestro.amazon.webcontent.NoAnchorFallback
import maestro.amazon.webcontent.WebContentConfig
import maestro.amazon.webcontent.WebViewFocus
import maestro.plugins.PluginValidationException
import java.io.File
import java.io.IOException
import java.util.regex.PatternSyntaxException

/**
 * Reads a `configureWebContent` profile file into a [WebContentConfig]. The keys a file may hold are the fields of
 * [Profile], all optional. The `fireOs` entry for the device's major version is laid over the common keys; a version
 * without an entry runs on the common keys. Inside a version entry, `device` holds entries keyed by regular expressions
 * matched against the device's `ro.product.name`; the one that matches is laid over the version's keys. Any other key,
 * or a value of the wrong type, fails with Jackson's message naming the key and the line. Relative paths are resolved
 * against the working directory.
 */
object WebContentConfigParser {

    private const val COMMAND = "configureWebContent"

    private val yaml = ObjectMapper(YAMLFactory()).registerModule(KotlinModule.Builder().build())

    /** The words a profile may write for the two enums. */
    private val FALLBACKS = mapOf("nativeOnly" to NoAnchorFallback.NATIVE_ONLY, "attachAtRoot" to NoAnchorFallback.ATTACH_AT_ROOT)
    private val FOCUS = mapOf("native" to WebViewFocus.NATIVE, "page" to WebViewFocus.PAGE)

    /**
     * The file as Jackson binds it. A `fireOs` entry holds the same keys and may add a `device` map; a `device` entry
     * holds the same keys and no map of either kind. An entry written without a value is allowed.
     */
    private class Profile(
        val script: String? = null,
        val sockets: Sockets? = null,
        val pages: Pages? = null,
        val placement: Placement? = null,
        val merge: Merge? = null,
        val fireOs: Map<String, Profile?>? = null,
        val device: Map<String, Profile?>? = null,
    )

    private class Sockets(val extra: Set<String>? = null)
    private class Pages(val include: List<String>? = null, val acceptBlankDescription: Boolean? = null)
    private class Placement(val fallback: String? = null, val anchor: List<String>? = null)
    private class Merge(
        val nativeStateWins: Boolean? = null,
        val syncTypedState: Boolean? = null,
        val webViewFocus: String? = null,
        val foldOffScreenById: Boolean? = null,
    )

    /** Builds the common keys and every `fireOs` and `device` entry, so a mistake anywhere in the file is reported without a device. */
    fun prevalidate(path: String) {
        val profile = read(path)
        profile.toConfig()
        profile.fireOs?.values?.filterNotNull()?.forEach { entry ->
            val version = profile.over(entry)
            version.toConfig()
            entry.device?.values?.filterNotNull()?.forEach { version.over(it).toConfig() }
        }
    }

    /**
     * Builds the configuration for a device reporting [osVersion]: the entry of its major version laid over the common
     * keys, then the `device` entry whose key matches the device's `ro.product.name`. [productName] is read only when
     * the version entry has `device` keys.
     */
    fun resolve(path: String, osVersion: String, productName: () -> String): WebContentConfig {
        val profile = read(path)
        val major = osVersion.substringBefore('.')
        val entry = profile.fireOs?.get(major) ?: return profile.toConfig()
        val version = profile.over(entry)
        val devices = entry.device.orEmpty()
        if (devices.isEmpty()) return version.toConfig()
        val name = productName()
        val matching = devices.filterKeys { Regex(it).matches(name) }
        if (matching.size > 1) fail("'fireOs.$major.device': '$name' matches more than one key: ${matching.keys}")
        val device = matching.values.singleOrNull() ?: return version.toConfig()
        return version.over(device).toConfig()
    }

    private fun read(path: String): Profile {
        val file = File(path)
        if (!file.isFile) fail("profile file not found: ${file.absolutePath}")
        val profile = try {
            yaml.readValue(file, Profile::class.java)
        } catch (e: IOException) {
            fail("profile ${file.absolutePath}: ${e.message}")
        } ?: fail("profile ${file.absolutePath}: no content")
        if (profile.device != null) fail("'device' is not a key at the top level; it goes inside a 'fireOs' entry")
        profile.fireOs?.forEach { (major, entry) ->
            if (entry?.fireOs != null) fail("'fireOs.$major.fireOs' is not a key")
            entry?.device?.forEach { (key, device) ->
                regex(key, "fireOs.$major.device")
                if (device?.fireOs != null || device?.device != null) fail("'fireOs.$major.device.$key' may not hold 'fireOs' or 'device'")
            }
        }
        return profile
    }

    /** This profile with the keys that [entry] sets replaced by the entry's values. */
    private fun Profile.over(entry: Profile) = Profile(
        script = entry.script ?: script,
        sockets = Sockets(entry.sockets?.extra ?: sockets?.extra),
        pages = Pages(entry.pages?.include ?: pages?.include, entry.pages?.acceptBlankDescription ?: pages?.acceptBlankDescription),
        placement = Placement(entry.placement?.fallback ?: placement?.fallback, entry.placement?.anchor ?: placement?.anchor),
        merge = Merge(
            entry.merge?.nativeStateWins ?: merge?.nativeStateWins,
            entry.merge?.syncTypedState ?: merge?.syncTypedState,
            entry.merge?.webViewFocus ?: merge?.webViewFocus,
            entry.merge?.foldOffScreenById ?: merge?.foldOffScreenById,
        ),
    )

    /** The framework's configuration; a key the file does not set keeps the framework's default. */
    private fun Profile.toConfig(): WebContentConfig {
        val default = WebContentConfig()
        return WebContentConfig(
            script = script?.let { readScript(it) },
            extraSockets = sockets?.extra?.map { it.removePrefix("@") }?.toSet() ?: default.extraSockets,
            includePages = pages?.include?.map { regex(it, "pages.include") } ?: default.includePages,
            acceptBlankDescription = pages?.acceptBlankDescription ?: default.acceptBlankDescription,
            anchors = placement?.anchor ?: default.anchors,
            fallback = placement?.fallback?.let { FALLBACKS[it] ?: fail("'placement.fallback' must be one of ${FALLBACKS.keys}, got '$it'") }
                ?: default.fallback,
            nativeStateWins = merge?.nativeStateWins ?: default.nativeStateWins,
            syncTypedState = merge?.syncTypedState ?: default.syncTypedState,
            webViewFocus = merge?.webViewFocus?.let { FOCUS[it] ?: fail("'merge.webViewFocus' must be one of ${FOCUS.keys}, got '$it'") }
                ?: default.webViewFocus,
            foldOffScreenById = merge?.foldOffScreenById ?: default.foldOffScreenById,
        )
    }

    private fun readScript(path: String): String {
        val file = File(path)
        if (!file.isFile) fail("script file not found: ${file.absolutePath}")
        return try {
            file.readText()
        } catch (e: IOException) {
            fail("script file ${file.absolutePath}: ${e.message}")
        }
    }

    private fun regex(pattern: String, key: String): Regex =
        try {
            Regex(pattern)
        } catch (e: PatternSyntaxException) {
            fail("'$key' pattern '$pattern' is not a valid regular expression: ${e.description}")
        }

    private fun fail(details: String): Nothing = throw PluginValidationException(COMMAND, details)
}
