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

package maestro.cli

import org.fusesource.jansi.Ansi
import org.fusesource.jansi.AnsiConsole
import org.fusesource.jansi.internal.CLibrary
import picocli.CommandLine

class DisableAnsiMixin {
    @CommandLine.Option(
        names = ["--no-color", "--no-ansi"],
        negatable = true,
        description = ["Enable / disable colors and ansi output"]
    )
    var enableANSIOutput = true

    companion object {
        var ansiEnabled = true
            private set

        fun executionStrategy(parseResult: CommandLine.ParseResult): Int {
            applyCLIMixin(parseResult)
            return CommandLine.RunLast().execute(parseResult)
        }

        private fun findFirstParserWithMatchedParamLabel(parseResult: CommandLine.ParseResult, paramLabel: String): CommandLine.ParseResult? {
            val found = parseResult.matchedOptions().find { it.paramLabel() == paramLabel }
            if (found != null) {
                return parseResult
            }

            parseResult.subcommands().forEach {
                return findFirstParserWithMatchedParamLabel(it, paramLabel) ?: return@forEach
            }

            return null
        }

        private fun applyCLIMixin(parseResult: CommandLine.ParseResult) {
            // Find the first mixin for which of the enable-ansi parameter was specified
            val parserWithANSIOption = findFirstParserWithMatchedParamLabel(parseResult, "<enableANSIOutput>")
            val mixin = parserWithANSIOption?.commandSpec()?.mixins()?.values?.firstNotNullOfOrNull { it.userObject() as? DisableAnsiMixin }

            val stdoutIsTTY = CLibrary.isatty(CLibrary.STDOUT_FILENO) != 0
            ansiEnabled = mixin?.enableANSIOutput // Use the param value if it was specified
                ?: stdoutIsTTY // Otherwise fall back to checking if output is a tty

            Ansi.setEnabled(ansiEnabled)

            if (ansiEnabled) {
                AnsiConsole.systemInstall()
            }
        }
    }
}
