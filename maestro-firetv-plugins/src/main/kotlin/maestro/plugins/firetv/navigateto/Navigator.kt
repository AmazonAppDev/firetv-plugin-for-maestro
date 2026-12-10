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

import maestro.plugins.firetv.shared.centerX
import maestro.plugins.firetv.shared.centerY
import maestro.plugins.firetv.shared.x2
import maestro.plugins.firetv.shared.y2
import maestro.Bounds
import maestro.KeyCode
import maestro.MaestroException
import maestro.TreeNode
import maestro.orchestra.ElementSelector
import maestro.plugins.sdk.ui.ElementAttribute
import org.slf4j.LoggerFactory
import kotlin.math.abs

/**
 * Platform-agnostic D-pad navigation engine.
 *
 * ## One principle: the FOCUSED element is ground truth.
 *
 * Everything the engine decides is answered by the currently focused element, read fresh
 * each step:
 *
 *   - **Arrived?**  Does the focused element (or the target it resolves to) match?
 *   - **Which way?** Press from the focused element's position toward the target's.
 *   - **Stuck?**    Did the focused element fail to move after the last press?
 *   - **Looping?**  Did focus return to an element seen earlier in this pass?
 *
 * ## Selector-driven, split into locate + arrive
 * The command is a standard Maestro [ElementSelector]. The engine splits it:
 *   - **locate** — the identity/relational clauses (`focused`/`selected` stripped). Used to
 *     *find* the target on screen each step (via [findElements], the OSS matching pipeline) so
 *     geometry can steer toward it BEFORE it is in the goal state.
 *   - **arriveState** — `focused`/`selected` from the selector, or null = "focused OR selected".
 *
 * Arrival, progress, and loop detection all key off focus/selection; [findElements] only
 * *locates* the target to compute a direction and to check arrival across every match.
 *
 * [pressKey], [descriptor], [getBounds], [isHighlighted] and [findElements] are lambdas so both
 * platform handlers share one implementation and the loop is unit-testable without a device.
 *
 * [pressKey] is expected to press AND wait for the app to settle before returning (the plugin
 * wires it to `Maestro.pressKey`, which settles by default), so every re-read after a press
 * sees a settled screen and the engine needs no separate settle step.
 */
class Navigator(
    private val descriptor: () -> TreeNode,
    private val pressKey: (KeyCode) -> Unit,
    private val getBounds: (TreeNode) -> Bounds?,
    private val isHighlighted: (TreeNode, ElementAttribute?, Boolean) -> Boolean,
    // Locates all elements matching a selector within a snapshot (OSS matching pipeline, wired to
    // Orchestration.findElements). Returns every match so ambiguity / duplicate labels are visible.
    private val findElements: (ElementSelector, TreeNode) -> List<TreeNode>,
) {
    private val logger = LoggerFactory.getLogger(Navigator::class.java)

    /**
     * Drives the remote until [selector]'s target reaches its goal state.
     *
     * The selector is split into two roles, because the target has to be findable *before* it is in
     * the goal state — otherwise there would be nothing to steer toward:
     *
     * ```
     * { text: "Play", focused: true }
     *        ↓                    ↓
     *   locate = { text: "Play" }   arriveState = FOCUSED
     *   (used every step to find    (used every step to ask
     *    the target and compute      "are we there yet?")
     *    a direction)
     * ```
     *
     * Runs a single pass. There is no retry in the opposite direction: when the target is on screen
     * geometry already steers toward it, and when it is off screen the author's `direction` says
     * which way it lies — so a pass that dead-ends means the flow is wrong (bad `direction`, or the
     * selector does not resolve to the node that takes focus), which is better surfaced than
     * silently compensated for.
     *
     * @return `true` on arrival — the plugin reports this as "the command mutated the UI".
     * @throws RuntimeException if the target is never reached; the message lists the possible causes,
     *   and the hierarchy is written to the debug log rather than attached.
     * @throws MaestroException.AssertionFailure if the selector is ambiguous, or if no direction can
     *   be determined (both raised by [runPass], which has the snapshot in scope).
     */
    fun navigate(selector: ElementSelector, data: NavigateToData): Boolean {
        // locate: strip the goal-state clauses so the target is findable before it is in state.
        val locate = selector.copy(focused = null, selected = null)
        // arrive: explicit focused/selected wins; otherwise null = "focused OR selected" in one
        // pass (different Fire TV / Vega screens mark the "current" item with one or the other).
        val arriveState: ElementAttribute? = when {
            selector.focused == true -> ElementAttribute.FOCUSED
            selector.selected == true -> ElementAttribute.SELECTED
            else -> null
        }

        if (runPass(locate, arriveState, data)) return true

        // The hierarchy goes to the debug log rather than onto the exception: it is large, and
        // fetching it costs a device round-trip, so only pay for it when debug logging is on.
        if (logger.isDebugEnabled) {
            logger.debug("[navigateTo] hierarchy on failure: {}", descriptor())
        }

        // Message-only: every diagnostic point is in the message itself so it always reaches the
        // user. The author's own selector is reported, not the localized one — `text` is expanded
        // into an alternation of every known translation before matching, which is unreadable here.
        throw RuntimeException(
            """
            navigateTo could not reach element: ${data.selector.description()}
            Pressed up to ${data.maxTries} time(s) per axis.

            Possible causes:
            - The selector resolves to a node that never receives focus. A label beside the
              focusable element cannot arrive - e.g. a rail's title is a sibling of its tiles, so
              target the rail itself, or the element that takes focus.
            - The target is not on screen yet. If it only renders after scrolling, set 'direction'
              so navigateTo can reveal it first.
            - The selector does not match what is on screen. 'text' is a full-match regex, so "Foo"
              will not match "Foo bar" - use ".*Foo.*". 'id' matches resource-id only, so a label
              that lives in content-desc must be matched with 'text'.
            - 'direction' points away from where the target actually lies.
            - A relational clause's reference element left the screen mid-traversal.
            - This screen does not mark its current item with focused or selected, so arrival
              cannot be verified by focus at all.
            """.trimIndent(),
        )
    }

    /**
     * One press-and-verify pass. Each step reads the screen **once** and derives everything from
     * that single snapshot, so focus, the target and their geometry can never disagree:
     *
     * ```
     * read snapshot ─┬─→ where is focus?        (focusedElement)
     *                ├─→ where is the target?   (findElements — matched against THIS snapshot)
     *                └─→ did anything move?     (progressSignature)
     *      ↓
     *   arrived? ──── yes ──→ optionally press CENTER, done
     *      ↓ no
     *   2+ matches? ── yes ─→ fail: ambiguous (we cannot know which one to steer toward)
     *      ↓ no
     *   stuck or looped? ─── yes ─→ flip axis once, else give up
     *      ↓ no
     *   press toward the target and repeat
     * ```
     *
     * Arrival is checked *before* the ambiguity rule on purpose: on the landing step a tile and a
     * mirror banner may both match, and arriving on the tile is the right outcome rather than a
     * failure.
     *
     * [NavigateToData.maxTries] is a **per-axis** budget: it restarts when the leading axis is
     * exhausted and the axis flips, since a flip means the previous axis is provably finished and its
     * spent presses say nothing about how many the new one needs.
     *
     * @param locate the selector with goal-state clauses stripped — used to find the target.
     * @param arriveState the goal state, or `null` for "focused OR selected".
     * @return `true` on arrival; `false` if the per-axis press budget ran out, or focus stopped
     *   moving / cycled and the one-time axis flip could not rescue it.
     */
    private fun runPass(
        locate: ElementSelector,
        arriveState: ElementAttribute?,
        data: NavigateToData,
    ): Boolean {
        val maxTries = data.maxTries
        val seenProgress = mutableSetOf<ProgressSignature>()
        var prevProgressSig: ProgressSignature? = null
        // Which axis to resolve first. Row-first (vertical, then horizontal) by default, BUT the
        // author's `direction` hint seeds the leading axis when given: a horizontal hint
        // (Left/Right) resolves the HORIZONTAL axis first, a vertical hint (Up/Down) the vertical.
        // For a visible target [directionToward] still steers TOWARD it on that axis (never away).
        // Once the leading axis is exhausted without arriving, [axisFlipped] lets us switch to the
        // other axis exactly once (see the stuck/loop block below).
        val directionHint = data.direction?.let { KeyCode.getByName(it) }
        var columnFirst = directionHint == KeyCode.REMOTE_LEFT || directionHint == KeyCode.REMOTE_RIGHT
        var axisFlipped = false

        logger.info("[navigateTo] === pass start (maxTries=$maxTries per axis, columnFirst=$columnFirst) ===")

        // [maxTries] is a PER-AXIS budget. `triesOnAxis` restarts at zero whenever the leading axis
        // is exhausted and we flip, so the new axis gets the author's full allowance rather than
        // whatever the previous one left over. A flip only happens because focus went stuck or
        // looped, i.e. the previous axis is provably finished, so its spent presses say nothing about
        // how many the new one needs. `step` counts every iteration across both axes, for logs only.
        var triesOnAxis = 0
        var step = 0
        while (triesOnAxis < maxTries) {
            triesOnAxis++
            step++
            val snapshot = descriptor()
            val focused = focusedElement(snapshot)
            // All elements matching the locate selector. Usually one; can be several when the same
            // target appears more than once on screen (e.g. a tile PLUS a preview banner that
            // mirrors the focused item). Arrival (below) checks them ALL; steering/progress use the
            // first. OSS matching already collapses ancestor+child pairs (deepestMatchingElement).
            val matches = findElements(locate, snapshot)
            val match = matches.firstOrNull()
            // Progress keys off the focused element AND the current selection: on list/menu
            // screens a focusable container holds focus while `selected` walks its children,
            // so focus alone looks frozen. See [progressSignature].
            val fromFirst = steersFromFirst(snapshot, match)
            val progressSig = progressSignature(if (fromFirst) snapshot.aggregate().first(::isFocused) else focused, snapshot)

            // 1. Arrived? Check EVERY match, not just the first: the same target can appear more
            // than once (e.g. a tile PLUS a preview banner that mirrors the focused item), and
            // landing on any of them is arrival. Only ON-SCREEN matches count — a scrolled-off node
            // with the same label reports garbage bounds (real dumps contain inverted rectangles
            // like [656,988][1218,980]), and with andSelect a false arrival would press CENTER on
            // the wrong element. FocusResolver judges each candidate purely from tree relationships:
            // the node itself, a bounded ancestor, or a descendant. Passing `focused` is what lets it
            // discard ancestors shared with the cursor, so a focused rail row cannot grant arrival on
            // every tile it contains.
            val arrived = matches.any { node ->
                isOnScreen(node) && FocusResolver.isArrived(node, arriveState, snapshot, focused, isHighlighted)
            }
            if (arrived) {
                logger.info("[navigateTo] step $step | ARRIVED (state=${arriveState?.attribute ?: "focused|selected"}). andSelect=${data.andSelect}")
                if (data.andSelect) {
                    // pressKey settles internally, so a following navigateTo reads the new
                    // screen after the select-triggered transition, not mid-transition.
                    pressKey(KeyCode.REMOTE_CENTER)
                }
                return true
            }

            // Rule 1: ambiguous target. If we did NOT arrive yet 2+ DISTINCT elements match, we
            // cannot know which one to steer toward — fail loudly rather than silently picking the
            // first (which would pass "by luck"). This runs AFTER the arrival check on purpose: at
            // a landing step the tile and a mirror banner both match, but arrival already succeeded
            // on the tile, so we never reach here. deepestMatchingElement collapsed ancestor+child
            // pairs, so these are genuinely separate elements (e.g. two same-named tiles).
            if (matches.size >= 2) {
                throw MaestroException.AssertionFailure(
                    "navigateTo: ambiguous target matches ${matches.size} elements " +
                        "[${matches.joinToString { describe(it) }}]. " +
                        "Refine with a more specific selector (regex is full-match).",
                    snapshot,
                    "Ambiguous after $step step(s). Matched: " +
                        "${matches.joinToString { describe(it) }}. Narrow the selector with `id` if it " +
                        "is unique, a relational clause such as `containsDescendants`, or a basic " +
                        "clause such as `size` when the duplicates are an ancestor/descendant pair.",
                )
            }

            // 2/3. Has the current axis exhausted without arriving? Two ways:
            //   STUCK: focus/selection unchanged since the last press. A settle race can return
            //     a stale, byte-identical read, so CONFIRM with one more read (which presses
            //     nothing, so it can't overshoot) before believing it.
            //   LOOP: focus/selection returned to a state already seen this pass — the row /
            //     keyboard wrapped around. Movement happened but cycled, so no debounce needed.
            val stuck = progressSig != null && progressSig == prevProgressSig
            if (stuck) {
                val recheck = descriptor()
                val recheckSig = progressSignature(if (fromFirst) recheck.aggregate().firstOrNull(::isFocused) else focusedElement(recheck), recheck)
                if (recheckSig == null || recheckSig != prevProgressSig) {
                    // Stale read — focus had actually moved. Discard this step; the next
                    // iteration reads the true state fresh (no press, so no overshoot). It still
                    // costs one try, so a persistently stale read cannot spin forever.
                    continue
                }
            }
            val looped = progressSig != null && !stuck && progressSig in seenProgress
            if (stuck || looped) {
                // Leading axis exhausted (blocked or wrapped) without arriving. Axis-alternation:
                // switch to the OTHER axis exactly once (bidirectional — works whether we started
                // row-first or, via the direction hint, column-first) as long as the target is
                // on-screen to steer the new axis toward. [directionToward] then resolves that axis
                // and, once aligned, resumes toward the target. The one-flip cap ([axisFlipped])
                // prevents oscillating between axes. If the flip is already spent, or the target is
                // not on screen to steer the new axis toward, this is terminal: pressing further
                // would only repeat what is already known not to move focus.
                if (!axisFlipped && match != null && isOnScreen(match)) {
                    columnFirst = !columnFirst
                    axisFlipped = true
                    seenProgress.clear()
                    prevProgressSig = null
                    // Fresh budget: this axis has not been tried yet.
                    triesOnAxis = 0
                    logger.info(
                        "[navigateTo] step $step | axis flipped (${if (stuck) "stuck" else "looped"}) " +
                            "→ columnFirst=$columnFirst, budget reset to $maxTries",
                    )
                } else {
                    logger.info("[navigateTo] step $step | giving up (${if (stuck) "stuck" else "looped"})")
                    return false
                }
            }
            if (progressSig != null) seenProgress.add(progressSig)

            // 4. Press toward the target (column-first once the vertical axis has been blocked).
            // No direction available means there is nothing sensible to press: fail now rather than
            // burn the budget on a guess (see chooseDirection).
            val direction = chooseDirection(data, match, snapshot, columnFirst)
                ?: throw MaestroException.AssertionFailure(
                    "navigateTo: cannot determine a direction to press toward " +
                        locate.description(),
                    snapshot,
                    if (focused == null) {
                        "Nothing on screen is focused, so there is no cursor to move. Make sure the " +
                            "screen has focus before navigateTo, or supply a 'direction' to press blindly."
                    } else {
                        "The target is not in the view hierarchy, so there is no geometry to steer " +
                            "by. Supply a 'direction' (e.g. \"Remote Dpad Down\") so navigateTo can " +
                            "press toward it, and confirm the target's text/id appears in the dump " +
                            "once it is on screen."
                    },
                )
            prevProgressSig = progressSig
            pressKey(direction)
        }
        return false
    }

    /**
     * Direction to press, in priority order:
     *   1. GEOMETRY: target visible & on-screen → press from focus toward it (row-first).
     *   2. author-supplied direction hint (target not yet visible — e.g. off-screen menu).
     *
     * There is deliberately NO default direction. `null` means "no basis for a press" — either the
     * target is not in the hierarchy and no `direction` was given to reveal it, or it is on screen
     * but geometry could not produce a heading (nothing focused, so there is no cursor to move
     * from). Guessing DOWN in those cases spends the whole press budget and then reports a vague
     * "could not reach element"; [runPass] instead fails immediately and says which of the two it
     * was.
     */
    private fun chooseDirection(
        data: NavigateToData,
        match: TreeNode?,
        snapshot: TreeNode,
        columnFirst: Boolean,
    ): KeyCode? {
        // Geometry first — but only when the matched node is genuinely on-screen. A node
        // with non-positive-size bounds (scrolled off, e.g. y2 < y1) is in the tree but not
        // visible; its coordinates are garbage, so skip it and fall back below.
        if (match != null && isOnScreen(match)) {
            directionToward(match, snapshot, columnFirst)?.let { return it }
        }
        return data.direction?.let { KeyCode.getByName(it) }
    }

    /** True if the node's bounds describe a real, positive-area rectangle on screen. */
    private fun isOnScreen(node: TreeNode): Boolean {
        val b = getBounds(node) ?: return false
        return b.width > 0 && b.height > 0
    }

    /**
     * Direction to move focus toward a visible [target]. D-pad grids can't move diagonally, so
     * one axis is resolved before the other:
     *
     *  - **Row-first** (default): resolve the VERTICAL axis first (until focus and target share
     *    a row, i.e. their vertical spans overlap), then the horizontal axis.
     *  - **Column-first** ([columnFirst] = true): resolve the HORIZONTAL axis first, then vertical.
     *
     * Null if there is no focused element, the target has no bounds, or focus already overlaps
     * the target on the leading axis (nothing to move).
     *
     * ## Oversized focus (feature rotator) caveat — VERTICAL only
     * "Same row" is normally vertical box-overlap. That breaks when the FOCUSED element is far
     * TALLER than the target — e.g. a full-screen feature rotator whose bounds vertically contain
     * a tile below it. When focus is more than ~2× the target's HEIGHT, we judge the row by CENTER
     * distance instead, so a real vertical gap presses toward the target. Deliberately NOT applied
     * to width (left-aligned lists share a column by overlapping the left edge).
     */
    private fun directionToward(target: TreeNode, root: TreeNode, columnFirst: Boolean = false): KeyCode? {
        val from = steeringOrigin(root, target)?.let { getBounds(it) } ?: return null
        val to = getBounds(target) ?: return null

        val targetHeight = to.y2 - to.y

        // sameRow by CENTRE distance, never edge overlap. When focus is a container that ENCLOSES
        // the target — a list/menu that holds focus itself (`menu_item_list`), or the featured
        // rotator — their vertical spans always overlap, so "do the spans touch?" is a meaningless
        // question: it answers "same row" for every option, the engine only ever tries the
        // horizontal axis, and with equal centreX that yields dx = 0 → no direction at all.
        // Centre distance answers it correctly for enclosing AND adjacent boxes (two stacked rows
        // sharing a 1px boundary read as different rows, which is what they visually are).
        //
        // This generalises an earlier `focusMuchTaller` special case that applied exactly this rule,
        // but only when focus was more than twice the target's height — a threshold a two-option
        // menu misses by one pixel (container 207 vs 2 x 104). Anything that satisfied that
        // condition is unaffected, since it already took this path.
        val sameRow = abs(from.centerY - to.centerY) < targetHeight / 2
        val sameCol = from.x < to.x2 && to.x < from.x2

        if (columnFirst) {
            if (!sameCol) {
                val dx = to.centerX - from.centerX
                return if (dx == 0) null else if (dx > 0) KeyCode.REMOTE_RIGHT else KeyCode.REMOTE_LEFT
            }
            if (to.centerY == from.centerY) return null
            return if (to.centerY > from.centerY) KeyCode.REMOTE_DOWN else KeyCode.REMOTE_UP
        }

        if (!sameRow) {
            return if (to.centerY >= from.centerY) KeyCode.REMOTE_DOWN else KeyCode.REMOTE_UP
        }
        val dx = to.centerX - from.centerX
        if (dx == 0) return null
        return if (dx > 0) KeyCode.REMOTE_RIGHT else KeyCode.REMOTE_LEFT
    }

    /**
     * The focused node in [root], or null if nothing is focused (common mid-transition, and on
     * screens that mark the current item with `selected` instead).
     *
     * Vega reports two nested `focused="true"` nodes for a WebView (the host element stays focused
     * while the focused DOM element sits inside it), so this takes the first focused node that has
     * no focused descendant: the real cursor, and the same node as before when only one is focused.
     * Only nodes with bounds count: Vega also publishes a boundless `focusable focused="true"` trait
     * marker under every focused element, and that is not an element focus can be on.
     * Arrival never relies on it alone: it is passed to [FocusResolver.isArrived] only
     * to decide which ancestors are shared with the cursor, and the arrival verdict comes from the
     * matched node's own tree relationships.
     */
    private fun focusedElement(root: TreeNode): TreeNode? =
        root.aggregate().firstOrNull { node ->
            isFocused(node) && node.children.none { child -> child.aggregate().any(::isFocused) }
        }

    private fun isFocused(node: TreeNode) = isHighlighted(node, ElementAttribute.FOCUSED, false) && getBounds(node) != null

    /**
     * The node to steer from and to judge progress on: the focused element, or the first focused node when the
     * on-screen [target] lies outside it. In a Vega WebView the first focused node is the host, which stays focused
     * around the focused DOM element; DOM bounds are relative to the WebView, so a target outside the host is driven
     * from the host, whose bounds are on screen.
     */
    private fun steeringOrigin(root: TreeNode, target: TreeNode?): TreeNode? =
        if (steersFromFirst(root, target)) root.aggregate().first(::isFocused) else focusedElement(root)

    private fun steersFromFirst(root: TreeNode, target: TreeNode?): Boolean {
        if (target == null || !isOnScreen(target)) return false
        val first = root.aggregate().firstOrNull(::isFocused) ?: return false
        return first.aggregate().none { it === target }
    }

    /**
     * Combined progress key for stuck/loop detection: the focused element PLUS the current
     * selection. Focus alone is not enough — on list/menu screens a focusable *container* holds
     * `focused` while the item cursor is a `selected` child that walks the list. A step counts as
     * progress if EITHER focus or the selection changed.
     */
    private fun progressSignature(focused: TreeNode?, root: TreeNode): ProgressSignature? {
        val focusSig = nodeSignature(focused)
        val selectedSigs = selectedSignature(root)
        // Null means "no identity to compare" and DISABLES stuck/loop detection for the step (every
        // guard is `progressSig != null && ...`), so it must stay reserved for "nothing identifiable
        // on screen" — never returned for a screen that merely has no selection.
        if (focusSig == null && selectedSigs.isEmpty()) return null
        return ProgressSignature(focusSig, selectedSigs)
    }

    /**
     * Signatures of ALL nodes currently marked `selected=true`, so a persistent selected element
     * elsewhere can't freeze the signature. Only the `selected` attribute is read — this is NOT the
     * fragile whole-hierarchy diff.
     *
     * Sorted into a canonical order: the order carries no meaning, it just makes two reads of the
     * same screen compare equal regardless of traversal order.
     */
    private fun selectedSignature(root: TreeNode): List<Signature> =
        root.aggregate()
            .filter { isHighlighted(it, ElementAttribute.SELECTED, false) }
            .mapNotNull { nodeSignature(it) }
            .sortedWith(
                compareBy(Signature::accText, Signature::text, Signature::resId, Signature::bounds),
            )

    /**
     * Identity of one node for progress/loop detection: every identity-bearing attribute, plus
     * bounds. A data class rather than a joined string so equality is structural — Fire TV and Vega
     * ids legitimately contain the characters any separator would use (a real Vega `test_id` is
     * `podiumItem,refid=FIRE_CHANNELS|amzn1.aecs.stream…|-666808842|ic_provider=FC|…`), which a
     * delimited string cannot represent unambiguously.
     */
    private data class Signature(
        val accText: String,
        val text: String,
        val resId: String,
        val bounds: String,
    )

    /**
     * What "where are we" means for one step: the focused node plus every selected node. Compared
     * whole — a step counts as progress if EITHER changed, which is what makes list screens work
     * where a container keeps focus while `selected` walks its children.
     */
    private data class ProgressSignature(
        val focus: Signature?,
        val selected: List<Signature>,
    )

    /**
     * Position-anchored identity of a node, for progress/loop detection.
     *
     * All three labels are captured rather than the first non-blank one: two nodes can share one
     * (adjacent tiles with the same `accessibilityText`) yet differ in another, and on a scrolling
     * rail — where the focus ring keeps the same bounds while items move under it — the label is the
     * only thing that distinguishes them. Bounds are included so label-less rows stay distinct by
     * position, and a real carousel wrap (same labels AND same bounds) is still recognised as a loop.
     *
     * Kept deliberately NARROW — only these fields, never the whole attribute map. The comparison is
     * all-or-nothing, so one volatile attribute (`scrollable` flipping at a row's end, `enabled`
     * toggling while a tile loads) would make every step look like progress and silently disable
     * stuck detection, which is what triggers the axis flip.
     *
     * Null when the node carries no identity at all (no labels and no bounds) — see the note in
     * [progressSignature] on what null switches off.
     */
    private fun nodeSignature(node: TreeNode?): Signature? {
        val a = node?.attributes ?: return null
        val accText = a[ElementAttribute.ACCESSIBILITY_TEXT.attribute]?.trim().orEmpty()
        val text = a[ElementAttribute.TEXT.attribute]?.trim().orEmpty()
        val resId = a[ElementAttribute.RESOURCE_ID.attribute]?.trim().orEmpty()
        val bounds = getBounds(node)?.let { "${it.x},${it.y},${it.x2},${it.y2}" } ?: ""
        if (accText.isEmpty() && text.isEmpty() && resId.isEmpty() && bounds.isEmpty()) return null
        return Signature(accText, text, resId, bounds)
    }

    /**
     * Compact node description for logs / error messages: label + bounds.
     *
     * Unlike [nodeSignature] this is for humans, so it takes the single most readable label rather
     * than concatenating all of them. `text` comes first because it is what the author most likely
     * wrote in the selector.
     */
    private fun describe(node: TreeNode?): String {
        if (node == null) return "NOT FOUND"
        val a = node.attributes
        val label = a[ElementAttribute.TEXT.attribute]?.takeUnless { it.isBlank() }
            ?: a[ElementAttribute.ACCESSIBILITY_TEXT.attribute]?.takeUnless { it.isBlank() }
            ?: a[ElementAttribute.RESOURCE_ID.attribute].orEmpty()
        return "$label @${a[ElementAttribute.BOUNDS.attribute]}"
    }
}
