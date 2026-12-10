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

package maestro.cli.command

import maestro.cli.CliError
import maestro.orchestra.error.SyntaxError
import maestro.orchestra.yaml.YamlCommandReader
import picocli.CommandLine
import java.io.File
import java.util.concurrent.Callable

@CommandLine.Command(
    name = "check-syntax",
    description = [
        "Check syntax of Maestro code"
    ]
)
class CheckSyntaxCommand : Callable<Int> {

    @CommandLine.Parameters(
        index = "0",
        description = ["Check syntax of Maestro flow file or \"-\" for stdin"],
    )
    private lateinit var file: File

    override fun call(): Int {
        val maestroCode = if (file.path == "-") {
            System.`in`.readBytes().toString(Charsets.UTF_8)
        } else {
            if (!file.exists()) throw CliError("File does not exist: ${file.absolutePath}")
            file.readText()
        }
        if (maestroCode.isBlank()) throw CliError("Maestro code is empty.")
        try {
            YamlCommandReader.checkSyntax(maestroCode)
            println("OK")
        } catch (e: SyntaxError) {
            throw CliError(e.message)
        }
        return 0
    }
}
