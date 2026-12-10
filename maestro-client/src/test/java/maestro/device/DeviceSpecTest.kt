/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package maestro.device

import com.google.common.truth.Truth.assertThat
import maestro.device.locale.LocaleValidationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class DeviceSpecTest {
    @Test
    fun `resolve Android with no overrides uses defaults`() {
        val spec = DeviceSpec.fromRequest(DeviceSpecRequest.Android()) as DeviceSpec.Android

        assertThat(spec.platform).isEqualTo(Platform.ANDROID)
        assertThat(spec.model).isEqualTo("pixel_6")
        assertThat(spec.os).isEqualTo("android-33")
        assertThat(spec.locale.code).isEqualTo("en_US")
        assertThat(spec.orientation).isEqualTo(DeviceOrientation.PORTRAIT)
        assertThat(spec.disableAnimations).isEqualTo(true)
    }

    @Test
    fun `resolve iOS with no overrides uses defaults`() {
        val spec = DeviceSpec.fromRequest(DeviceSpecRequest.Ios()) as DeviceSpec.Ios

        assertThat(spec.platform).isEqualTo(Platform.IOS)
        assertThat(spec.model).isEqualTo("iPhone-11")
        assertThat(spec.os).isEqualTo("iOS-17-5")
        assertThat(spec.locale.code).isEqualTo("en_US")
        assertThat(spec.orientation).isEqualTo(DeviceOrientation.PORTRAIT)
        assertThat(spec.disableAnimations).isEqualTo(true)
        assertThat(spec.snapshotKeyHonorModalViews).isEqualTo(true)
    }

    @Test
    fun `resolve Web with no overrides uses defaults`() {
        val spec = DeviceSpec.fromRequest(DeviceSpecRequest.Web()) as DeviceSpec.Web

        assertThat(spec.platform).isEqualTo(Platform.WEB)
        assertThat(spec.model).isEqualTo("chromium")
        assertThat(spec.os).isEqualTo("default")
        assertThat(spec.locale.code).isEqualTo("en_US")
    }

    @Test
    fun `resolve uses explicit values when provided`() {
        val spec = DeviceSpec.fromRequest(
            DeviceSpecRequest.Android(
                model = "pixel_xl",
                os = "android-33",
                locale = "de_DE",
                orientation = DeviceOrientation.LANDSCAPE_LEFT,
                cpuArchitecture = CPU_ARCHITECTURE.ARM64,
            )
        ) as DeviceSpec.Android

        assertThat(spec.model).isEqualTo("pixel_xl")
        assertThat(spec.os).isEqualTo("android-33")
        assertThat(spec.emulatorImage).isEqualTo("system-images;android-33;google_apis;arm64-v8a")
        assertThat(spec.locale.languageCode).isEqualTo("de")
        assertThat(spec.locale.countryCode).isEqualTo("DE")
        assertThat(spec.orientation).isEqualTo(DeviceOrientation.LANDSCAPE_LEFT)
    }

    @Test
    fun `resolve also update image when system architecture is different`() {
        val spec = DeviceSpec.fromRequest(
            DeviceSpecRequest.Android(
                model = "pixel_xl",
                os = "android-33",
                locale = "de_DE",
                orientation = DeviceOrientation.LANDSCAPE_LEFT,
                cpuArchitecture = CPU_ARCHITECTURE.X86_64,
            )
        ) as DeviceSpec.Android

        assertThat(spec.emulatorImage).isEqualTo("system-images;android-33;google_apis;x86_64")
    }

    @Test
    fun `resolve Android throws on invalid locale combination like ar_US`() {
        assertThrows<LocaleValidationException> {
            DeviceSpec.fromRequest(DeviceSpecRequest.Android(locale = "ar_US"))
        }
    }

    @Test
    fun `resolve Android throws on unsupported language code`() {
        assertThrows<LocaleValidationException> {
            DeviceSpec.fromRequest(DeviceSpecRequest.Android(locale = "xx_US"))
        }
    }

    @Test
    fun `resolve Android throws on malformed locale missing country`() {
        assertThrows<LocaleValidationException> {
            DeviceSpec.fromRequest(DeviceSpecRequest.Android(locale = "en"))
        }
    }
}
