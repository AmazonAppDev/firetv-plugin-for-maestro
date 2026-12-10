/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *  Modifications Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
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

import maestro.cli.api.ApiClient
import picocli.CommandLine
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.Exception

object ErrorReporter {

    private val executor = Executors.newCachedThreadPool {
        Executors.defaultThreadFactory().newThread(it).apply { isDaemon = true }
    }

    fun report(exception: Exception, parseResult: CommandLine.ParseResult) {
        if (!Telemetry.ENABLED) return // TELEMETRY-DISABLED: no error reports to mobile.dev
        val args = parseResult.expandedArgs()
        val scrubbedArgs = args.mapIndexed { idx, arg ->
            if (idx > 0 && args[idx - 1] in listOf("-e", "--env")) {
                val (key, value) = arg.split("=", limit = 2)
                key + "=" + hashString(value)
            } else arg
        }

        val task = executor.submit {
            ApiClient(EnvUtils.BASE_API_URL).sendErrorReport(
                exception,
                scrubbedArgs.joinToString(" ")
            )
        }

        runCatching { task.get(1, TimeUnit.SECONDS) }
    }

    private fun hashString(input: String): String {
        return MessageDigest
            .getInstance("SHA-256")
            .digest(input.toByteArray())
            .fold(StringBuilder()) { sb, it ->
                sb.append("%02x".format(it))
            }.toString()
    }

}
