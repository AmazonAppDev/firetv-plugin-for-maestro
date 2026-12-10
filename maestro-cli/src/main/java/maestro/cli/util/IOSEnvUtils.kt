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

package maestro.cli.util

import java.io.IOException
import kotlin.io.path.Path

object IOSEnvUtils {

    val simulatorRuntimes: List<String>
        get() {
            // See also: https://stackoverflow.com/a/78755176/7009800

            val topLevelDirs = Path("/Library/Developer/CoreSimulator/Volumes").toFile()
                .listFiles()
                ?.filter { it.exists() } ?: emptyList()

            val installedRuntimes = topLevelDirs
                .map { it.resolve("Library/Developer/CoreSimulator/Profiles/Runtimes") }
                .map { it.listFiles() ?: emptyArray() }
                .reduceOrNull { acc, list -> acc + list }
                ?.map { file -> file.nameWithoutExtension } ?: emptyList()

            return installedRuntimes
        }

    val xcodeVersion: String?
        get() {
            val lines = try {
                runProcess("xcodebuild", "-version")
            } catch (e: IOException) {
                // Xcode toolchain is probably not installed
                return null
            }

            if (lines.size == 2 && lines.first().contains(' ')) {
                // Correct xcodebuild invocation is always 2 lines. Example:
                //   $ xcodebuild -version
                //   Xcode 15.4
                //   Build version 15F31d
                return lines.first().split(' ')[1]
            }

            return null
        }
}
