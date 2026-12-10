/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package maestro.plugins.firetv.navigateto

import maestro.orchestra.ElementSelector

/**
 * Command arguments for `navigateTo`.
 *
 * ## Selector-based, consistent with OSS commands
 * The command body IS a standard Maestro selector — the same grammar `tapOn`/`assertVisible`
 * accept (`text`, `id`, relational `above`/`below`/`containsDescendants`/`childOf`, and the state
 * clauses `focused`/`selected`). It is parsed at parse time via
 * [maestro.plugins.PluginParseContext.parseSelector], so this command carries a finished
 * [ElementSelector] exactly as a built-in command does — nothing is deferred to execution.
 *
 * The three control keys below are navigateTo's own and are peeled off the body before parsing, so
 * they never reach the selector.
 *
 * ## How arrival is expressed
 * The engine splits the selector into two roles:
 *  - **locate** — the identity/relational clauses (with `focused`/`selected` stripped), used to find
 *    the target on screen each step so geometry can steer toward it before it is in state.
 *  - **arrive** — `focused: true` → arrive when focused, `selected: true` → arrive when selected,
 *    neither set → the default "focused OR selected".
 *
 * @property selector  The target, parsed from the command body (minus the control keys).
 * @property direction Direction hint (e.g. "Remote Dpad Left"), with two roles depending on whether
 *                     the target is on screen.
 *                     **REQUIRED when the target is NOT in the hierarchy** — it is the blind press
 *                     direction that reveals it, and without it navigateTo has nothing to steer by,
 *                     so the command fails rather than guessing.
 *                     **Optional when the target IS visible** — geometry steers, and the hint only
 *                     seeds the LEADING axis to resolve first: a horizontal hint (Left/Right)
 *                     resolves the horizontal axis before the vertical, a vertical hint the reverse,
 *                     after which navigation switches to the other axis. Geometry still steers
 *                     toward the target on that axis (never away). Omit for row-first.
 * @property andSelect Press CENTER once the target is reached.
 * @property maxTries  Per-axis safety cap on key presses.
 */
data class NavigateToData(
    val selector: ElementSelector,
    val direction: String? = null,
    val andSelect: Boolean = false,
    val maxTries: Int = 30,
)
