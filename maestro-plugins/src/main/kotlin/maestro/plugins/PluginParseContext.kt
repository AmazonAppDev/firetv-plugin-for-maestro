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

import maestro.orchestra.ElementSelector

/**
 * Parse-time capabilities exposed to plugins, passed into [CommandPlugin.parseCommand].
 *
 * Parse-time counterpart to [PluginExecutionContext]. Parsing happens while the YAML flow is being
 * read — before the command dispatcher exists — so parse-time helpers cannot be reached through
 * [Orchestration], which is execution-scoped.
 *
 * The capabilities are supplied as functions by the OSS parsing layer, which owns the
 * implementations. That keeps this class free of any dependency on the modules those
 * implementations live in, and lets new capabilities be added here without changing
 * [CommandPlugin.parseCommand]'s signature or any existing plugin.
 */
class PluginParseContext(
    private val selectorParser: (Any?) -> ElementSelector,
) {

    /**
     * Parses a raw YAML value — a `String` shorthand or a `Map`, as handed to
     * [CommandPlugin.parseCommand] — into an [ElementSelector], using the exact same conversion the
     * built-in commands use. Lets a plugin accept standard Maestro selector syntax
     * (text/id/relational/state) without hand-rolling a parser.
     *
     * @throws IllegalArgumentException if [raw] is not a valid selector shape.
     */
    fun parseSelector(raw: Any?): ElementSelector = selectorParser(raw)
}
