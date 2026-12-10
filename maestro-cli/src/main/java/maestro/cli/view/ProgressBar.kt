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

import maestro.cli.DisableAnsiMixin
import org.fusesource.jansi.Ansi

class ProgressBar(private val width: Int) {

    private var progressWidth: Int? = null
    private var alreadyPrinted = 0

    fun set(progress: Float) {
        if (DisableAnsiMixin.ansiEnabled) {
            val progressWidth = (progress * width).toInt()
            if (progressWidth == this.progressWidth) return
            this.progressWidth = progressWidth
            val ansi = Ansi.ansi()
            ansi.cursorToColumn(0)
            ansi.fgCyan()
            repeat(progressWidth) { ansi.a("█") }
            repeat(width - progressWidth) { ansi.a("░") }
            ansi.fgDefault()
            System.err.print(ansi)
        } else {
            val progressFactor = (progress * width).toInt()
            var amountToAdd = progressFactor - alreadyPrinted
            if (amountToAdd < 0) amountToAdd = 0
            alreadyPrinted = progressFactor
            print(".".repeat(amountToAdd))
        }
    }
}
