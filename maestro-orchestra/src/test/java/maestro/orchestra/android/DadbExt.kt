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

package maestro.orchestra.android

import dadb.AdbShellResponse
import dadb.Dadb
import java.io.IOException

fun Dadb.fileExists(filePath: String): Boolean {
    return tryShell("[ -f $filePath ] && echo 1 || echo 0").contains("1")
}

private fun Dadb.tryShell(command: String): String {
    val response: AdbShellResponse = try {
        shell(command)
    } catch (e: IOException) {
        throw ShellException(e.message, e)
    }
    if (response.exitCode != 0) {
        throw ShellException(response.allOutput)
    }
    return response.output
}

class ShellException: Throwable {
    internal constructor(message: String?) : super(message)
    internal constructor(message: String?, e: Exception?) : super(message, e)
}