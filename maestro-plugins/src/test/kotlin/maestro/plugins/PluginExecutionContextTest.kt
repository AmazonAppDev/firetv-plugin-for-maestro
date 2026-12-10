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

package maestro.plugins

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import maestro.Maestro
import maestro.js.JsEngine
import maestro.plugins.sdk.PluginSDK
import maestro.utils.Insights
import org.junit.jupiter.api.Test
import java.nio.file.Paths

class PluginExecutionContextTest {

    @Test
    fun `context holds all provided values`() {
        val maestro = mockk<Maestro>(relaxed = true)
        val jsEngine = mockk<JsEngine>(relaxed = true)
        val insights = mockk<Insights>(relaxed = true)
        val screenshotsDir = Paths.get("/tmp/screenshots")
        val pluginsdk = mockk<PluginSDK>(relaxed = true)
        val orchestration = mockk<Orchestration>(relaxed = true)

        val context = PluginExecutionContext(
            maestro = maestro,
            jsEngine = jsEngine,
            config = null,
            httpClient = null,
            screenshotsDir = screenshotsDir,
            insights = insights,
            lookupTimeoutMs = 7000,
            pluginsdk = pluginsdk,
            orchestration = orchestration,
        )

        assertThat(context.maestro).isSameInstanceAs(maestro)
        assertThat(context.jsEngine).isSameInstanceAs(jsEngine)
        assertThat(context.config).isNull()
        assertThat(context.httpClient).isNull()
        assertThat(context.screenshotsDir).isEqualTo(screenshotsDir)
        assertThat(context.insights).isSameInstanceAs(insights)
        assertThat(context.lookupTimeoutMs).isEqualTo(7000)
        assertThat(context.pluginsdk).isSameInstanceAs(pluginsdk)
        assertThat(context.orchestration).isSameInstanceAs(orchestration)
    }

    @Test
    fun `context copy works correctly`() {
        val context = PluginExecutionContext(
            maestro = mockk(relaxed = true),
            jsEngine = mockk(relaxed = true),
            config = null,
            httpClient = null,
            screenshotsDir = null,
            insights = mockk(relaxed = true),
            lookupTimeoutMs = 5000,
            pluginsdk = mockk(relaxed = true),
            orchestration = mockk(relaxed = true),
        )

        val copied = context.copy(lookupTimeoutMs = 10000)
        assertThat(copied.lookupTimeoutMs).isEqualTo(10000)
        assertThat(copied.maestro).isSameInstanceAs(context.maestro)
    }

    @Test
    fun `context equals and hashCode`() {
        val maestro = mockk<Maestro>(relaxed = true)
        val jsEngine = mockk<JsEngine>(relaxed = true)
        val insights = mockk<Insights>(relaxed = true)

        val pluginsdk = mockk<PluginSDK>(relaxed = true)
        val orchestration = mockk<Orchestration>(relaxed = true)
        val ctx1 = PluginExecutionContext(maestro, jsEngine, null, null, null, insights, 5000, pluginsdk, orchestration)
        val ctx2 = PluginExecutionContext(maestro, jsEngine, null, null, null, insights, 5000, pluginsdk, orchestration)

        assertThat(ctx1).isEqualTo(ctx2)
        assertThat(ctx1.hashCode()).isEqualTo(ctx2.hashCode())
    }

    @Test
    fun `context toString contains class name`() {
        val context = PluginExecutionContext(
            maestro = mockk(relaxed = true),
            jsEngine = mockk(relaxed = true),
            config = null,
            httpClient = null,
            screenshotsDir = null,
            insights = mockk(relaxed = true),
            lookupTimeoutMs = 5000,
            pluginsdk = mockk(relaxed = true),
            orchestration = mockk(relaxed = true),
        )

        assertThat(context.toString()).contains("PluginExecutionContext")
        assertThat(context.toString()).contains("lookupTimeoutMs=5000")
    }
}
