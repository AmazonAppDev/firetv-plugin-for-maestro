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

package maestro.plugins.firetv.configurewebcontent

import com.fasterxml.jackson.core.JsonLocation
import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import maestro.Driver
import maestro.Maestro
import maestro.js.JsEngine
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import maestro.plugins.sdk.PluginSDK
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class ConfigureWebContentPluginTest {

    @TempDir
    lateinit var dir: Path

    private val fos8Profile = "fireOs:\n  \"8\":\n    sockets:\n      extra: [extra-socket]\n"

    @Test
    fun parseCommand_acceptsDefaultOrAProfilePath_andRejectsTheRest() {
        val plugin = ConfigureWebContentPlugin()
        val location = JsonLocation.NA

        assertThat(plugin.parseCommand("default", location).profilePath).isNull()
        val path = profile(fos8Profile)
        assertThat(plugin.parseCommand(path, location).profilePath).isEqualTo(path)
        // a path with a ${...} reference is validated at execution, once evaluated
        assertThat(plugin.parseCommand("\${PROFILE_DIR}/p.yaml", location).profilePath).isEqualTo("\${PROFILE_DIR}/p.yaml")
        // a reference that evaluates to the word default removes the profile, like the literal word
        val jsEngine: JsEngine = mockk { every { evaluateScript("PROFILE", any(), any(), any()) } returns "default" }
        assertThat(plugin.evaluateScripts(ConfigureWebContentData("\${PROFILE}"), jsEngine).profilePath).isNull()

        assertThrows<PluginValidationException> { plugin.parseCommand(profile("fireOs:\n  \"8\":\n    typo: 1\n"), location) }
        assertThrows<PluginValidationException> { plugin.parseCommand(mapOf("merge" to mapOf("syncTypedState" to true)), location) }
    }

    @Test
    fun execute_handsTheProfilePathToTheSdk_andNullForDefault() {
        val installed = mutableListOf<String?>()
        val sdk: PluginSDK = mockk(relaxed = true) { every { webContent.configure(captureNullable(installed)) } just Runs }
        val path = profile(fos8Profile)

        assertThat(execute(ConfigureWebContentData(profilePath = path), sdk)).isFalse()
        execute(ConfigureWebContentData(), sdk)

        assertThat(installed).containsExactly(path, null).inOrder()
    }

    private var files = 0

    private fun profile(yaml: String): String = dir.resolve("profile${files++}.yaml").toFile().apply { writeText(yaml) }.path

    private fun execute(data: ConfigureWebContentData, sdk: PluginSDK): Boolean =
        ConfigureWebContentPlugin().androidHandler.execute(
            data,
            PluginExecutionContext(
                maestro = Maestro(mockk<Driver>(relaxed = true)),
                jsEngine = mockk(relaxed = true),
                config = null,
                httpClient = null,
                screenshotsDir = null,
                insights = mockk(relaxed = true),
                lookupTimeoutMs = 0L,
                pluginsdk = sdk,
                orchestration = mockk(relaxed = true),
            ),
        )
}
