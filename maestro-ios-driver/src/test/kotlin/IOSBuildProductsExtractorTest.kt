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

import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.jupiter.api.Assertions.assertTrue
import util.IOSDeviceType
import xcuitest.installer.Context
import xcuitest.installer.IOSBuildProductsExtractor
import java.nio.file.Files
import java.nio.file.Path

class IOSBuildProductsExtractorTest {

    private lateinit var target: Path

    @Before
    fun setUp() {
        target = Files.createTempDirectory("test-path")
    }

    @Test
    fun `test drivers are extracted in expected structure for simulator`() {
        // when
        IOSBuildProductsExtractor(
            target,
            context = Context.CLI,
            deviceType = IOSDeviceType.SIMULATOR,
        ).extract("driver-iphoneSimulator")

        // then
        val configFile = target.resolve("maestro-driver-ios-config.xctestrun")
        val appDir = target.resolve("Debug-iPhoneSimulator/maestro-driver-ios.app")
        val runnerDir = target.resolve("Debug-iPhoneSimulator/maestro-driver-iosUITests-Runner.app")

        assertTrue(Files.exists(configFile), "$configFile does not exist")
        assertTrue(Files.isDirectory(appDir), "$appDir is not a directory")
        assertTrue(Files.isDirectory(runnerDir), "$runnerDir is not a directory")
    }

    @After
    fun tearDown() {
        target.toFile().deleteRecursively()
    }
}