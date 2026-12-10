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

import maestro.plugins.firetv.shared.VALID_DIRECTIONS
import maestro.plugins.firetv.shared.translateSelector
import com.fasterxml.jackson.core.JsonLocation
import maestro.KeyCode
import maestro.ViewHierarchy
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginParseContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

/**
 * Unified D-pad navigation command that supersedes navigateOnList and findAndExecuteRemoteMoves.
 *
 * The command body is a standard Maestro selector (the same grammar as `tapOn`/`assertVisible`).
 * navigateTo drives the remote to bring the selected element to the requested state (focused or
 * selected), verifying focus after every move. Handles lists, rails, grids, off-screen
 * (scrollable) targets, and parent/child focus mismatches.
 *
 * ```yaml
 * # simplest form — press toward "Settings" until it is focused or selected
 * - navigateTo: "Settings"
 *
 * # equivalent, written out
 * - navigateTo:
 *     text: "Settings"
 *
 * # a narrowed target, an explicit goal state, and a hint for which way to sweep first
 * - navigateTo:
 *     id: "scrollableRow_reference_Sponsored.*"   # `id` is a full-match regex
 *     focused: true                               # omit for "focused OR selected"
 *     direction: "Remote Dpad Down"               # required if the target starts off-screen
 *     maxTries: 15
 *     andSelect: true                             # press CENTER once reached
 * ```
 *
 * `direction`, `maxTries` and `andSelect` are navigateTo's own keys; **every other key is part of
 * the selector**. A `text` and/or `id` anchor is required — see [parseCommand].
 */
class NavigateToPlugin : CommandPlugin<NavigateToData> {

    private val logger = LoggerFactory.getLogger(NavigateToPlugin::class.java)

    override val commandName = "navigateTo"
    override val commandClass = NavigateToData::class.java

    /**
     * Splits the command body into navigateTo's own [CONTROL_KEYS] and the selector, then converts
     * the selector with the built-in parser so the command carries a finished [ElementSelector] —
     * exactly as a built-in command does. Nothing is deferred to execution.
     *
     * ```yaml
     * - navigateTo:
     *     text: "Play"          # ─┐ selector  → ElementSelector(textRegex="Play", below=…)
     *     below: { text: "S1" } # ─┘
     *     maxTries: 15          # ── control key → NavigateToData.maxTries
     * ```
     *
     * Everything is validated here rather than mid-flow, so a bad command fails before the run
     * starts: an unsupported clause, a selector with no `text`/`id` anchor, a misspelled
     * `direction`, or a non-positive `maxTries`.
     *
     * @throws PluginValidationException if the body is neither a map nor a string, the selector is
     *   malformed or unsupported, or a control key is invalid.
     */
    override fun parseCommand(
        yamlContent: Any?,
        location: JsonLocation,
        context: PluginParseContext,
    ): NavigateToData {
        // Bare string shorthand: the whole value is a text selector.
        if (yamlContent is String) {
            return NavigateToData(selector = context.parseSelector(yamlContent))
        }

        val map = yamlContent as? Map<*, *>
            ?: throw PluginValidationException(commandName, "Expected a map or string")

        // Peel navigateTo's own control keys; everything else IS the selector body, converted by the
        // same OSS parser the built-in commands use.
        val direction = map["direction"]?.let {
            it as? String ?: throw PluginValidationException(
                commandName,
                "'direction' must be a string such as \"Remote Dpad Down\", got: ${it::class.simpleName}",
            )
        }
        val andSelect = map["andSelect"] as? Boolean ?: false
        val maxTries = (map["maxTries"] as? Number)?.toInt() ?: 30
        val selectorMap = map.filterKeys { it.toString() !in CONTROL_KEYS }

        val unsupported = selectorMap.keys.map { it.toString() }.filter { it in UNSUPPORTED_SELECTOR_KEYS }
        if (unsupported.isNotEmpty()) {
            throw PluginValidationException(
                commandName,
                "Selector field(s) not supported by navigateTo: ${unsupported.joinToString()}",
            )
        }

        // A malformed selector surfaces as IllegalArgumentException (Jackson's convertValue, or an
        // unknown `traits` value) or IllegalStateException (unrecognised selector shape). Both mean
        // "the YAML is wrong", so translate them into a PluginValidationException that names the
        // command and the offending line. PluginValidationException carries no cause, so log the
        // original first — that is the only place the full Jackson chain survives. Errors are not
        // caught.
        val selector = try {
            context.parseSelector(selectorMap)
        } catch (e: RuntimeException) {
            logger.debug("$commandName: could not parse selector $selectorMap", e)
            throw PluginValidationException(commandName, "Invalid selector: ${e.message}")
        }

        // navigateTo re-locates the target on EVERY step as the screen scrolls, so the target must
        // have a STABLE self-identity: require `text` and/or `id`. Relational clauses
        // (above/below/leftOf/rightOf/containsDescendants/childOf) and state clauses
        // (focused/selected) can refine the target, but on their own they cannot identify it — a
        // relational relationship is a static layout fact (it doesn't indicate arrival) and its
        // reference can scroll off-screen mid-navigation, which would break re-location. So a
        // pure-relational / pure-state selector (no text/id anchor) is rejected.
        if (selector.textRegex == null && selector.idRegex == null) {
            throw PluginValidationException(
                commandName,
                "Must provide 'text' and/or 'id' to identify the target. Relational clauses " +
                    "(above/below/leftOf/rightOf/containsDescendants/childOf) and state clauses " +
                    "(focused/selected) refine the target but cannot identify it alone.",
            )
        }
        // Validate the direction hint at parse time so a typo fails before the run starts: an
        // unrecognised name is dropped by KeyCode.getByName, and the command would then fail later
        // with "cannot determine a direction to press" instead of naming the misspelling.
        // A `${...}` expression cannot be checked yet — evaluateScripts resolves it — so those are
        // deferred and re-validated there once the value is known.
        direction?.takeUnless { it.contains("\${") }?.let { requireDirection(it) }
        if (maxTries <= 0) {
            throw PluginValidationException(commandName, "'maxTries' must be greater than 0")
        }

        return NavigateToData(
            selector = selector,
            direction = direction,
            andSelect = andSelect,
            maxTries = maxTries,
        )
    }

    /**
     * Not supported: navigateTo's target IS a selector, and parsing one requires the
     * [PluginParseContext] overload above. Failing here is deliberate — returning a placeholder
     * selector would constrain nothing and let navigation "arrive" on an arbitrary element.
     */
    override fun parseCommand(yamlContent: Any?, location: JsonLocation): NavigateToData =
        throw PluginValidationException(
            commandName,
            "parseCommand(yamlContent, location) is not implemented for $commandName — " +
                "its selector can only be parsed via the PluginParseContext overload.",
        )

    /**
     * [direction] must name one of the four D-pad directions ([VALID_DIRECTIONS]), as for `navigateOnList`: any other
     * key (Center, Home, a media key) would be pressed on every step instead of moving focus, and a misspelt name
     * would only fail later with "cannot determine a direction to press".
     */
    private fun requireDirection(direction: String) {
        val code = KeyCode.getByName(direction)
        if (code == null || code !in VALID_DIRECTIONS) {
            throw PluginValidationException(
                commandName,
                "Invalid 'direction': $direction. Must be one of: ${VALID_DIRECTIONS.joinToString { "\"${it.description}\"" }}",
            )
        }
    }

    /**
     * Resolves `${...}` expressions, recursively for the selector (so nested relational clauses are
     * covered too) and for the `direction` hint.
     *
     * ```yaml
     * - navigateTo:
     *     text: "${profileName}"       # → "Test21au" before navigation starts
     *     direction: "${sweepDir}"     # → "Remote Dpad Down", validated once resolved
     * ```
     *
     * `direction` is re-validated here because [parseCommand] has to skip unresolved expressions:
     * `"${'$'}{sweepDir}"` is not a KeyCode name, so checking it at parse time would reject every
     * script-supplied direction. Since `direction` is required whenever the target starts off-screen,
     * a shared subflow parameterising it via `runFlow`/`env` is a reasonable thing to write.
     */
    override fun evaluateScripts(commandData: NavigateToData, jsEngine: JsEngine): NavigateToData {
        val direction = commandData.direction?.evaluateScripts(jsEngine)
        direction?.let { requireDirection(it) }
        return commandData.copy(
            selector = commandData.selector.evaluateScripts(jsEngine),
            direction = direction,
        )
    }

    /**
     * One-line summary shown in the run output, e.g.
     * `Navigate to "Play", Below "Season 1" and select`.
     */
    override fun getDescription(commandData: NavigateToData): String = buildString {
        // ElementSelector.description() renders the clauses readably, as built-in commands do.
        append("Navigate to ${commandData.selector.description()}")
        if (commandData.andSelect) append(" and select")
    }

    /**
     * Localizes the text query, then wires [Navigator]'s five capabilities to the SDK and runs the
     * loop. Android and Vega share this handler: everything platform-specific is reached through
     * the SDK, so the engine itself has no per-platform branches.
     */
    override val androidHandler = object : PlatformHandler<NavigateToData> {
        override fun execute(commandData: NavigateToData, context: PluginExecutionContext): Boolean {
            val maestro = context.maestro
            // The selector was parsed at parse time and its scripts resolved in evaluateScripts, so
            // only localization is left. translateSelector recurses through the relational clauses,
            // so a nested `below: { text: ... }` is translated too — same helper as assertVisible /
            // assertNotVisible / extendedWaitUntil. `id` is never localized.
            val localized = translateSelector(commandData.selector, context.pluginsdk.localization)

            val navigator = Navigator(
                descriptor = { maestro.driver.contentDescriptor() },
                // Maestro.pressKey presses AND waits for the app to settle (waitForAppToSettle
                // defaults true), so every re-read after a press sees a settled screen.
                pressKey = { code -> maestro.pressKey(code) },
                // Geometry via the SDK's UiClientInterface.getBounds (not a plugin-local parser).
                getBounds = { node -> context.pluginsdk.ui.getBounds(node) },
                // State check via the SDK's UiClientInterface.isSelected. A null state means
                // focused OR selected (single pass); checkChildren picks self-only vs subtree.
                isHighlighted = { node, state, checkChildren -> context.pluginsdk.ui.isSelected(node, state, checkChildren) },
                // Locate matches via the OSS matching pipeline against the in-hand snapshot
                // (Orchestration.findElements → buildFilter), so no plugin-local matcher is needed.
                findElements = { sel, snapshot -> context.orchestration.findElements(sel, ViewHierarchy(snapshot)) },
            )
            return navigator.navigate(localized, commandData)
        }
    }

    override val vegaHandler = androidHandler

    companion object {
        // navigateTo's own keys — everything else in the command map is the selector.
        // (`label` and `optional` never appear here: PluginManager strips those framework keys
        // before calling parseCommand.)
        private val CONTROL_KEYS = setOf("direction", "andSelect", "maxTries")
        // Selector fields navigateTo can't honor. `css` is web-only and needs the CSS engine, which
        // has no meaning on a Fire TV / Vega native hierarchy. Rejected at parse time so the flow
        // fails with a clear message instead of the clause being silently ignored.
        private val UNSUPPORTED_SELECTOR_KEYS = setOf("css")
    }
}
