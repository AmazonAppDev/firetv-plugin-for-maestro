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

import com.google.common.truth.Truth.assertThat
import maestro.amazon.webcontent.NoAnchorFallback
import maestro.amazon.webcontent.WebViewFocus
import maestro.plugins.PluginValidationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class WebContentConfigParserTest {

    @TempDir
    lateinit var dir: Path

    @Test
    fun everyKey_isMapped_andTheFireOsEntryOfTheDeviceIsLaidOverTheCommonKeys() {
        val scriptSource = "window.maestro = { getContentDescription: () => null }"
        val script = file("extractor.js", scriptSource)
        val profile = file(
            "profile.yaml",
            """
            script: ${script.path}
            pages:
              include: ["^Title"]
            placement:
              fallback: attachAtRoot
            fireOs:
              "8":
                sockets:
                  extra: ["@extra-socket"]
                pages:
                  acceptBlankDescription: true
                placement:
                  anchor: [app:id/container, app:id/other_container]
                merge:
                  nativeStateWins: true
                  syncTypedState: true
                  webViewFocus: page
                  foldOffScreenById: true
            """.trimIndent()
        )

        val fos8 = WebContentConfigParser.resolve(profile.path, "8.0", noProductName)
        assertThat(fos8.script).isEqualTo(scriptSource)
        assertThat(fos8.includePages.map { it.pattern }).containsExactly("^Title")
        // the entry's placement sets the anchor only: the common fallback survives
        assertThat(fos8.fallback).isEqualTo(NoAnchorFallback.ATTACH_AT_ROOT)
        assertThat(fos8.anchors).containsExactly("app:id/container", "app:id/other_container").inOrder()
        assertThat(fos8.extraSockets).containsExactly("extra-socket")
        assertThat(fos8.acceptBlankDescription).isTrue()
        assertThat(fos8.nativeStateWins).isTrue()
        assertThat(fos8.syncTypedState).isTrue()
        assertThat(fos8.webViewFocus).isEqualTo(WebViewFocus.PAGE)
        assertThat(fos8.foldOffScreenById).isTrue()

        // a version without an entry runs on the common keys
        val fos14 = WebContentConfigParser.resolve(profile.path, "14", noProductName)
        assertThat(fos14.script).isEqualTo(scriptSource)
        assertThat(fos14.includePages.map { it.pattern }).containsExactly("^Title")
        assertThat(fos14.fallback).isEqualTo(NoAnchorFallback.ATTACH_AT_ROOT)
        assertThat(fos14.anchors).isEmpty()
        assertThat(fos14.extraSockets).isEmpty()
        assertThat(fos14.acceptBlankDescription).isFalse()
        assertThat(fos14.nativeStateWins).isFalse()
        assertThat(fos14.webViewFocus).isEqualTo(WebViewFocus.NATIVE)
        assertThat(fos14.foldOffScreenById).isFalse()
    }

    @Test
    fun deviceEntry_insideTheVersionEntry_isLaidOverIt_forTheMatchingDeviceOnly() {
        val profile = file(
            "device.yaml",
            """
            fireOs:
              "14":
                sockets:
                  extra: [content_shell_devtools_remote]
                placement:
                  anchor: [app:id/container, app:id/other_container]
                device:
                  devicea_eu:
                    placement:
                      anchor: [app:id/container]
                  "deviceb.*":
                    sockets:
                      extra: [vendor-devtools-socket]
            """.trimIndent()
        )

        // the matching entry replaces the keys it sets and leaves the version's other keys
        val deviceA = WebContentConfigParser.resolve(profile.path, "14") { "devicea_eu" }
        assertThat(deviceA.anchors).containsExactly("app:id/container")
        assertThat(deviceA.extraSockets).containsExactly("content_shell_devtools_remote")
        // a key is a regular expression matched against the whole name
        assertThat(WebContentConfigParser.resolve(profile.path, "14") { "deviceb_eu" }.extraSockets).containsExactly("vendor-devtools-socket")
        // no matching key: the version entry alone
        assertThat(WebContentConfigParser.resolve(profile.path, "14") { "other" }.anchors).hasSize(2)
        // the name is not read for a version without device keys
        assertThat(WebContentConfigParser.resolve(profile.path, "8.0", noProductName).anchors).isEmpty()
    }

    @Test
    fun mistakes_areRejected_whereverTheyAreInTheFile() {
        assertFails("Unrecognized field \"typo\"") { parse("typo: 1") }
        assertFails("Unrecognized field \"exclude\"") { parse("pages:\n  exclude: [x]") }
        assertFails("'merge.webViewFocus' must be one of [native, page], got 'cursor'") { parse("merge:\n  webViewFocus: cursor") }
        assertFails("'placement.fallback' must be one of [nativeOnly, attachAtRoot], got 'ATTACHATROOT'") {
            parse("placement:\n  fallback: ATTACHATROOT")
        }
        assertFails("'pages.include' pattern '(' is not a valid regular expression") { parse("pages:\n  include: [\"(\"]") }
        val missing = dir.resolve("nope.js").toFile()
        assertFails("script file not found: ${missing.absolutePath}") { parse("script: ${missing.path}") }
        val unreadable = file("locked.js", "x").apply { setReadable(false) }
        if (!unreadable.canRead()) assertFails("script file ${unreadable.absolutePath}: ") { parse("script: ${unreadable.path}") }
        assertFails("profile file not found") { WebContentConfigParser.resolve(dir.resolve("nope.yaml").toString(), "8.0", noProductName) }
        assertFails("No content") { parse("") }
        assertFails(": no content") { parse("---\n") }
        assertFails("'fireOs.8.fireOs' is not a key") { parse("fireOs:\n  \"8\":\n    fireOs: {}") }
        assertFails("'device' is not a key at the top level") { parse("device:\n  x: {}") }
        assertFails("'fireOs.8.device.x' may not hold") { parse("fireOs:\n  \"8\":\n    device:\n      x:\n        fireOs: {}") }
        assertFails("'fireOs.8.device' pattern '(' is not a valid regular expression") { parse("fireOs:\n  \"8\":\n    device:\n      \"(\": {}") }
        val twoKeys = file("two.yaml", "fireOs:\n  \"8\":\n    device:\n      \"devicea.*\": {}\n      devicea_eu: {}\n")
        assertFails("'fireOs.8.device': 'devicea_eu' matches more than one key") { WebContentConfigParser.resolve(twoKeys.path, "8.0") { "devicea_eu" } }

        // prevalidate checks every entry; resolve builds only the device's
        val otherDevice = file("other.yaml", "fireOs:\n  \"8\": {}\n  \"14\":\n    merge:\n      webViewFocus: cursor\n")
        assertThat(WebContentConfigParser.resolve(otherDevice.path, "8.0", noProductName).webViewFocus).isEqualTo(WebViewFocus.NATIVE)
        assertFails("'merge.webViewFocus' must be one of") { WebContentConfigParser.prevalidate(otherDevice.path) }
        val badDevice = file("bad-device.yaml", "fireOs:\n  \"14\":\n    device:\n      x:\n        merge:\n          webViewFocus: cursor\n")
        assertThat(WebContentConfigParser.resolve(badDevice.path, "8.0", noProductName).webViewFocus).isEqualTo(WebViewFocus.NATIVE)
        assertFails("'merge.webViewFocus' must be one of") { WebContentConfigParser.prevalidate(badDevice.path) }

        // a bare major key and an entry written without a value are accepted
        assertThat(parse("fireOs:\n  8:\n    merge:\n      syncTypedState: true").syncTypedState).isTrue()
        assertThat(parse("fireOs:\n  \"8\":\n").syncTypedState).isFalse()
    }

    private var files = 0

    /** Fails the test if the parser asks for the product name, which it may do only for a version entry with `device` keys. */
    private val noProductName: () -> String = { error("the product name was read for a profile without device keys") }

    private fun parse(yaml: String) = WebContentConfigParser.resolve(file("profile${files++}.yaml", yaml).path, "8.0", noProductName)

    private fun file(name: String, content: String): File = dir.resolve(name).toFile().apply { writeText(content) }

    private fun assertFails(expectedFragment: String, block: () -> Unit) {
        assertThat(assertThrows<PluginValidationException>(block).message).contains(expectedFragment)
    }
}
