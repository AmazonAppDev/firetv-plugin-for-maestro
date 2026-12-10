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

package maestro.test

import com.google.common.truth.Truth.assertThat
import maestro.js.GraalJsEngine
import maestro.js.RhinoJsEngine
import org.junit.jupiter.api.Test

// Covers the JS engine platform rebind used by multi-device switchTo: after a switch,
// Orchestra calls setPlatform() so ${maestro.platform} reflects the newly active device
// WITHOUT reinitializing the engine (which would wipe copiedText / env state).
class SessionSwitchJsEngineTest {

    @Test
    fun `platform reflects the value the engine was created with`() {
        val engine = GraalJsEngine(platform = "android")
        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("android")
    }

    @Test
    fun `setPlatform rebinds the platform seen by scripts`() {
        val engine = GraalJsEngine(platform = "android")

        engine.setPlatform("web")

        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("web")
    }

    @Test
    fun `setPlatform supports repeated switches back and forth`() {
        val engine = GraalJsEngine(platform = "android")

        engine.setPlatform("web")
        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("web")

        engine.setPlatform("ios")
        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("ios")

        engine.setPlatform("android")
        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("android")
    }

    @Test
    fun `setPlatform to the same value is a no-op`() {
        val engine = GraalJsEngine(platform = "android")

        engine.setPlatform("android")

        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("android")
    }

    @Test
    fun `setPlatform preserves copiedText and env state`() {
        val engine = GraalJsEngine(platform = "android")
        engine.setCopiedText("preserved-text")
        engine.putEnv("MY_VAR", "preserved-env")

        engine.setPlatform("web")

        assertThat(engine.evaluateScript("maestro.copiedText").toString()).isEqualTo("preserved-text")
        assertThat(engine.evaluateScript("MY_VAR").toString()).isEqualTo("preserved-env")
        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("web")
    }

    @Test
    fun `env and copiedText set AFTER a platform switch are still visible`() {
        val engine = GraalJsEngine(platform = "android")

        engine.setPlatform("web")
        engine.setCopiedText("after-switch")
        engine.putEnv("LATE_VAR", "late-value")

        assertThat(engine.evaluateScript("maestro.copiedText").toString()).isEqualTo("after-switch")
        assertThat(engine.evaluateScript("LATE_VAR").toString()).isEqualTo("late-value")
    }

    // Rhino is the deprecated engine (Graal is default), but the multi-device switch
    // path calls setPlatform on whichever engine is active, so cover Rhino too.

    @Test
    fun `Rhino - platform reflects the value the engine was created with`() {
        val engine = RhinoJsEngine(platform = "android")
        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("android")
    }

    @Test
    fun `Rhino - setPlatform rebinds the platform seen by scripts`() {
        val engine = RhinoJsEngine(platform = "android")

        engine.setPlatform("web")

        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("web")
    }

    @Test
    fun `Rhino - setPlatform preserves copiedText state`() {
        val engine = RhinoJsEngine(platform = "android")
        engine.setCopiedText("preserved-text")

        engine.setPlatform("web")

        assertThat(engine.evaluateScript("maestro.copiedText").toString()).isEqualTo("preserved-text")
        assertThat(engine.evaluateScript("maestro.platform").toString()).isEqualTo("web")
    }
}
