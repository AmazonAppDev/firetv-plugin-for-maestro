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

package maestro.cli.command

import maestro.cli.DisableAnsiMixin
import maestro.cli.ShowHelpMixin
import maestro.cli.view.bold
import picocli.CommandLine
import java.util.concurrent.Callable

/**
 * Maestro's legacy browser-based Studio is not included (Maestro itself removed it in 2.6.0). The hidden
 * command stays so that scripts calling it get a clear message instead of an unknown-command error.
 */
@CommandLine.Command(
    name = "studio",
    hidden = true,
    description = ["Maestro Studio is not included in this distribution"],
)
class StudioCommand : Callable<Int> {

    @CommandLine.Mixin
    var disableANSIMixin: DisableAnsiMixin? = null

    @CommandLine.Mixin
    var showHelpMixin: ShowHelpMixin? = null

    override fun call(): Int {
        println()
        println("Maestro Studio is not included in Amazon Fire TV plugin for Maestro.".bold())
        println("Write flows in YAML and run them with: maestro test <flow.yaml>")
        println("Inspect a screen with: maestro hierarchy")
        println()
        return 0
    }
}
