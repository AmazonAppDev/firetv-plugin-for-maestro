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

package maestro.cli.view

import maestro.MaestroException
import maestro.orchestra.error.InvalidFlowFile
import maestro.orchestra.error.NoInputException
import maestro.orchestra.error.UnicodeNotSupportedError
import maestro.orchestra.error.ValidationError
import org.mozilla.javascript.EcmaError

object ErrorViewUtils {

    fun exceptionToMessage(e: Exception): String {
        return when (e) {
            is ValidationError -> e.message
            is NoInputException -> "No commands found in Flow file"
            is InvalidFlowFile -> "Flow file is invalid: ${e.flowPath}"
            is UnicodeNotSupportedError -> "Unicode character input is not supported: ${e.text}. Please use ASCII characters. Follow the issue: https://github.com/mobile-dev-inc/maestro/issues/146"
            is InterruptedException -> "Interrupted"
            is MaestroException -> e.message
            is EcmaError -> "${e.name}: ${e.message}}"
            else -> e.stackTraceToString()
        }
    }

}
