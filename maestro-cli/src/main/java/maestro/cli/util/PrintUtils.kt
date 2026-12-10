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

import org.fusesource.jansi.Ansi
import java.io.IOException
import kotlin.system.exitProcess

object PrintUtils {

    fun info(message: String, bold: Boolean = false, newline: Boolean = true) {
        val function: (Any) -> Unit = if (newline) ::println else ::print
        function(
            Ansi.ansi()
                .bold(apply = bold)
                .render(message)
                .boldOff()
        )
    }

    fun message(message: String) {
        println(Ansi.ansi().render("@|cyan \n$message|@"))
    }

    fun prompt(message: String): String {
        print(Ansi.ansi().render("\n@|yellow,bold $message\n>|@"))
        try {
            return readln().trim()
        } catch (e: IOException) {
            exitProcess(1)
        }
    }

    fun success(message: String, bold: Boolean = false) {
        println(
            Ansi.ansi()
                .render("\n")
                .fgBrightGreen()
                .bold(apply = bold)
                .render(message)
                .boldOff()
                .fgDefault()
        )
    }

    fun err(message: String, bold: Boolean = false) {
        println(
            Ansi.ansi()
                .render("\n")
                .fgRed()
                .bold(apply = bold)
                .render(message)
                .boldOff()
                .fgDefault()
        )
    }

    fun warn(message: String, bold: Boolean = false) {
        println(
            Ansi.ansi()
                .render("\n")
                .fgYellow()
                .bold(apply = bold)
                .render(message)
                .boldOff()
                .fgDefault()
        )
    }

    fun Ansi.bold(apply: Boolean = true): Ansi {
        return if (apply) {
            bold()
        } else {
            this
        }
    }

    fun clearConsole() {
        print("\u001b[H\u001b[2J")
        System.out.flush()
    }

}
