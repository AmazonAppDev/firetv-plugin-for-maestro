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

import maestro.TreeNode
import maestro.plugins.sdk.ui.ElementAttribute

/**
 * Decides whether a matched element has "arrived" at the requested [ElementAttribute].
 *
 * The node that carries the matchable text/id is often NOT the node that carries the
 * focus/selected flag. A tile may put the focus ring on the container while the label
 * lives on a child, or vice-versa. This resolver decouples the *match* node from the
 * *state* node using strictly TREE-based relationships:
 *
 *   1. state on the matched element itself
 *   2. state on an ancestor of the target that is NOT shared with the current focus
 *   3. state on a descendant (text on container, focus ring on inner child)
 *
 * ## Common-ancestor elimination (step 2), via a single-pass LCA
 *
 * An unbounded ancestor walk false-arrives whenever a shared parent carries the state: on a
 * rail, the focused row is an ancestor of every tile, so navigating from tile A toward tile B
 * "arrives" immediately because the focused row is B's ancestor too.
 *
 * The fix: an ancestor only counts as arrival if it lies on the TARGET's path strictly BELOW
 * the lowest common ancestor (LCA) of focus and target. Everything at/above the LCA is shared
 * with where focus already is, so its state says nothing about reaching the target.
 *
 * EXIT CASE: when focus is already ON the target — the focused node IS the target, or is an
 * ancestor of it (focus on the focusable container, label on a child) — the LCA of focus and
 * target IS the focused node. That must count as arrival, not be eliminated. So the rule is:
 * if LCA === focused (and focused has the state) → arrived; otherwise eliminate the LCA and
 * everything above it, and check the target-side remainder.
 *
 * Rather than two full DFS walks (one per node) plus an O(d²) filter, [findPaths] locates both
 * root→node paths in a SINGLE traversal; the LCA is where the two paths diverge.
 *
 * It deliberately does NOT use geometric containment (a full-screen focused rotator encloses
 * unrelated elements → false positive on Vega). Only tree relationships count.
 */
object FocusResolver {

    /**
     * True if [target] counts as having reached [state], judged from tree relationships rather than
     * geometry.
     *
     * ```
     * row            ← focus here, target = tile?  no  (shared ancestor is excluded, step 2)
     * ├── tileA      ← focus here, target = tileB? no  (sibling)
     * │   └── label  ← focus on tileA, target = label? YES (step 2 exit case: focus is an ancestor)
     * └── tileB
     * ```
     *
     * So the target must be the focused node itself, an ancestor of it, or hold it in its subtree —
     * a **sibling never arrives**, which is what stops a shared rail row from reporting arrival for
     * every tile it contains.
     *
     * Steps 2 and 3 both INFER arrival from a parent's or child's state, so they run only for the default
     * `state == null`. An explicit `focused`/`selected` in the selector names a state for the target
     * itself and is honoured literally: step 1 is then the sole check.
     *
     * @param state the wanted state, or `null` for "focused OR selected" — which also enables the
     *   ancestor (step 2) and descendant (step 3) inference.
     * @param root the snapshot both [target] and [focused] came from — paths are found by identity, so
     *   passing nodes from a different read silently disables step 2.
     */
    fun isArrived(
        target: TreeNode,
        state: ElementAttribute?,
        root: TreeNode,
        focused: TreeNode? = null,
        // Wired to the SDK's UiClientInterface.isSelected. Named for the TV-cursor semantics it
        // carries here: a null [state] means focused OR selected, i.e. "is this the highlighted
        // element". The Boolean is checkChildren: false = this node only (steps 1-2), true = the
        // node or any descendant (step 3). A lambda keeps this resolver SDK-agnostic/testable.
        isHighlighted: (TreeNode, ElementAttribute?, Boolean) -> Boolean,
    ): Boolean {
        // ─── 1. The target itself carries the state ────────────────────────────────────────────
        // The easy case: we matched exactly the node that is focused/selected.
        if (isHighlighted(target, state, false)) return true

        // Steps 2 and 3 INFER arrival from a NEIGHBOUR's state — an ancestor's or a descendant's
        // — so they run ONLY for the default (`state == null`, meaning "focused OR selected").
        // An explicit `focused:`/`selected:` is the author naming a state for the TARGET itself, so
        // it is honoured literally: step 1 above is then the sole check, and arrival is never
        // satisfied by a shared ancestor or by a child that happens to carry the state.
        if (state == null) {
            // ─── 2. An ancestor carries the state, but only one that is NOT shared with focus ──────
            // Needed because the matchable label often sits above the focus ring. Dangerous if done
            // naively: on a rail the focused ROW is an ancestor of every tile, so "is any ancestor
            // focused?" would report arrival for a tile we have not reached yet. The LCA is what
            // separates "an ancestor that means we got there" from "an ancestor we already shared".
            if (focused != null) {
                // Both root→node paths from a single DFS (TreeNode has no parent pointer, so lineage
                // can only be built downward from the root).
                //   e.g. target = row, focus = tileA inside it:
                //     targetPath = [root, grid, row]
                //     focusPath  = [root, grid, row, tileA]
                val (targetPath, focusPath) = findPaths(root, target, focused)
                if (targetPath != null && focusPath != null) {
                    // Walk both paths in lockstep while they are the SAME node; `lca` ends at the last
                    // shared index — the point where the target's lineage and focus's lineage diverge.
                    //   [root, grid, row, tileB]      target
                    //   [root, grid, row, tileA]      focus
                    //     ✓     ✓     ✓     ✗   → lca = index of `row`
                    var lca = -1
                    val limit = minOf(targetPath.size, focusPath.size)
                    while (lca + 1 < limit && targetPath[lca + 1] === focusPath[lca + 1]) lca++
                    val lcaNode = if (lca >= 0) targetPath[lca] else null

                    // EXIT CASE — the divergence point IS focus itself, i.e. focus is an ancestor of
                    // the target (focusable container, label on a child). Being focused on something
                    // that contains the target genuinely means we are there, so this must NOT be
                    // excluded by the rule below.
                    //   focus = container, target = its child:
                    //     targetPath = [root, navbar, container, child]
                    //     focusPath  = [root, navbar, container]        → lca = container === focused ✓
                    //
                    // ...UNLESS focus is a CURSOR CONTAINER, which keeps `focused` for itself and marks
                    // the current child with `selected` instead. There, focus on the container says
                    // nothing about WHICH child was reached: without this guard arrival would fire on
                    // every child at step 0, and `andSelect` would press CENTER on whichever child is
                    // selected. Skipping the exit case is not a refusal — the target's own lineage may
                    // still prove arrival below (e.g. the target sits inside the selected child, which
                    // the below-LCA check finds).
                    //   A focused=true
                    //   ├── B selected=true   ← the real cursor
                    //   ├── C                 ← target: NOT arrived
                    //   └── D
                    if (lcaNode != null && lcaNode === focused &&
                        !isCursorContainer(focused, isHighlighted) &&
                        isHighlighted(focused, state, false)
                    ) {
                        return true
                    }
                    // Otherwise consider only the target-side path STRICTLY BELOW the divergence point.
                    // Everything at or above it is shared with where focus already is, so its state says
                    // nothing about having reached the target. `it !== target` skips the target itself,
                    // which step 1 already checked.
                    //   target = tileB, focus = tileA, row focused:
                    //     drop(lca+1) = [tileB] → excluded as `target` → empty → no arrival ✅
                    //   (without this bound, the focused `row` would falsely arrive on every tile)
                    if (targetPath.drop(lca + 1).any { it !== target && isHighlighted(it, state, false) }) {
                        return true
                    }
                }
                // Paths are matched BY IDENTITY within `root`. If either node came from a different
                // screen read it simply is not in this tree, so findPaths returns null and this whole
                // step is skipped — steps 1 and 3 still apply. (This is why the caller must pass the
                // same snapshot the nodes came from.)
            }

            // ─── 3. A descendant carries the state ────────────────────────────────────────────────
            // (see the CURSOR CONTAINER note above for why step 2's exit case can be skipped)
            // The mirror of step 2: we matched a container and the focus ring is on something inside it
            // — e.g. the target is a rail row and focus landed on one of its tiles.
            return isHighlighted(target, state, true)
        }

        return false
    }

    /**
     * True if [container] keeps `focused` for itself while marking which of its children is current
     * with `selected` on that child — so the cursor lives one level down and focus on the container
     * alone does not mean any particular child has been reached.
     *
     * Identified by layout, not by widget type: more than one child, and one of them (or something
     * inside it) carrying `selected`. A launcher context menu is one instance; a single-child
     * wrapper (nav bar item, settings row) is not, and neither is a container whose children carry
     * no state at all.
     *
     * `selected` is pinned deliberately rather than using the caller's requested state: the signal
     * being detected is "a child holds the cursor", whatever state the caller asked about. The search
     * is per-child with checkChildren=true, so the container's OWN state never counts and children
     * wrapped one level deeper are still seen.
     */
    private fun isCursorContainer(
        container: TreeNode,
        isHighlighted: (TreeNode, ElementAttribute?, Boolean) -> Boolean,
    ): Boolean =
        container.children.size > 1 &&
            container.children.any { isHighlighted(it, ElementAttribute.SELECTED, true) }

    /**
     * Finds the ancestry of two nodes in one pass: returns the root→[a] and root→[b] paths,
     * inclusive of both endpoints, or null for either node that is not in this tree.
     *
     * A [TreeNode] has no parent pointer, so lineage cannot be walked upward — it has to be recorded
     * on the way *down* from the root. `stack` holds the current descent path, so at any moment it is
     * exactly "root → …ancestors… → cur"; landing on a wanted node snapshots it via `toList()`.
     *
     * ```
     * tree             stack while descending        captured
     * root             [root]
     * └── grid         [root, grid]
     *     └── row      [root, grid, row]             a = row   → pathA = [root, grid, row]
     *         ├── tileA  [root, grid, row, tileA]    b = tileA → pathB = [root, grid, row, tileA]
     *         └── tileB  (never visited — both found, so the search unwinds)
     * ```
     *
     * One DFS rather than two separate searches, abandoned as soon as both are found. The caller
     * compares the two paths to locate their divergence point — the LCA.
     *
     * Matching is by **identity** (`===`), not equality: [TreeNode] is a data class, so two distinct
     * on-screen elements with identical attributes would compare `==`. Identity also means a node
     * from a different screen read is simply absent here, and its path comes back null.
     */
    private fun findPaths(
        root: TreeNode,
        a: TreeNode,
        b: TreeNode,
    ): Pair<List<TreeNode>?, List<TreeNode>?> {
        var pathA: List<TreeNode>? = null
        var pathB: List<TreeNode>? = null
        val stack = ArrayDeque<TreeNode>()

        fun dfs(cur: TreeNode) {
            stack.addLast(cur)
            if (cur === a && pathA == null) pathA = stack.toList()
            if (cur === b && pathB == null) pathB = stack.toList()
            if (pathA == null || pathB == null) {
                for (child in cur.children) {
                    dfs(child)
                    if (pathA != null && pathB != null) break
                }
            }
            stack.removeLast()
        }
        dfs(root)
        return pathA to pathB
    }
}
