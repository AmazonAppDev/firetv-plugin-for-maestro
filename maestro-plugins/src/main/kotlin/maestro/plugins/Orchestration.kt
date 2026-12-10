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

package maestro.plugins

import maestro.TreeNode
import maestro.ViewHierarchy
import maestro.orchestra.ElementSelector
import maestro.orchestra.MaestroCommand

/**
 * Coordination capabilities exposed to plugin handlers. Distinct from
 * [maestro.plugins.sdk.PluginSDK] which exposes device-primitive building blocks.
 *
 * Orchestra provides the implementation as an anonymous object when
 * constructing [PluginExecutionContext].
 */
interface Orchestration {
    /**
     * Delegates [command] to the OSS built-in dispatcher (element lookup,
     * retries, settle waits, etc.). Use from plugin handlers that wrap or
     * translate a built-in command.
     *
     * Non-`suspend` to match [PlatformHandler.execute]. Orchestra bridges to
     * its `suspend` dispatcher internally; parent-coroutine cancellation
     * does NOT propagate through this call.
     *
     * @return `true` if the command mutated device state.
     */
    fun executeBuiltIn(command: MaestroCommand): Boolean

    /**
     * Resolves [selector] to ALL matching elements via the OSS matching pipeline (the same
     * filter builder the built-in commands use, including `deepestMatchingElement`). Pass
     * [hierarchy] to match against an already-captured snapshot instead of re-reading the
     * screen. Returns an empty list when nothing matches (does not throw), so callers can poll
     * and reason about multiple matches (e.g. ambiguity / duplicate labels).
     *
     * All selector clauses are honored, including the relational ones. Two consequences of reusing
     * the built-in pipeline: a selector carrying `index` narrows the result to a single element
     * (`index` is itself a "pick one" operator, applied last exactly as for built-in commands), so
     * ambiguity cannot be observed for such selectors.
     */
    fun findElements(selector: ElementSelector, hierarchy: ViewHierarchy? = null): List<TreeNode>
}
