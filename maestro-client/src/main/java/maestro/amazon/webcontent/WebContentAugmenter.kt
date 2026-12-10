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

package maestro.amazon.webcontent

import dadb.Dadb
import maestro.Maestro
import maestro.TreeNode
import org.slf4j.LoggerFactory
import java.io.Closeable
import java.io.IOException

/**
 * Adds the DOM trees of the browser pages running on a Fire TV device to its native view hierarchy, as the
 * installed [WebContentConfig] says: finds where the pages belong in the native tree, lists the browsers'
 * pages, selects the ones to read, evaluates the extractor script in each and places the resulting trees.
 */
internal class WebContentAugmenter(
    private val transport: DevToolsTransport,
) : Closeable {

    constructor(dadb: Dadb) : this(DevToolsTransport(dadb))

    /** The installed profile the no-script warning was last written for, so it is written once per profile. */
    private var warnedConfig: WebContentConfig? = null

    /**
     * Returns [native] with the browser pages added according to [config], or [native] itself when the tree
     * offers no place for them (no `WebView` node, none of the profile's anchors, and the profile does not ask
     * for attachment at the root) or when no page could be read.
     */
    fun augment(native: TreeNode, config: WebContentConfig): TreeNode {
        val nodes = native.aggregate()
        val merging = nodes.any { it.attributes["class"] == Placement.WEBVIEW_CLASS }
        val container = config.anchors.firstOrNull { id -> nodes.any { it.attributes["resource-id"] == id } }
        if (!merging && container == null && config.fallback == NoAnchorFallback.NATIVE_ONLY) return native

        if (config.script == null && !merging && warnedConfig != config) {
            warnedConfig = config
            LOGGER.warn("The profile sets no script; the pages are read with Maestro's bundled extractor, which reports no element state")
        }
        val script = config.script ?: UPSTREAM_SCRIPT

        val sockets = transport.listSockets(config.extraSockets)
        val pages = sockets.flatMap { socket ->
            try {
                transport.listPages(socket, config.acceptBlankDescription)
            } catch (e: IllegalStateException) {
                // A page list that does not parse skips that browser only, not the pages of the others.
                LOGGER.warn("Skipping the pages of DevTools socket $socket: ${e.message}")
                emptyList()
            }
        }
            .filter { page -> config.includePages.isEmpty() || config.includePages.any { it.containsMatchIn(page.title) } }
        val trees = pages.mapNotNull { extract(it, script) }

        LOGGER.debug(
            "merging={} container={} sockets={} pages={} extracted={}",
            merging, container, sockets, pages.size, trees.size,
        )
        if (trees.isEmpty()) return native

        return when {
            merging -> Placement.mergeByBounds(native, trees, config)
            container != null -> Placement.inject(native, trees, container)
            else -> Placement.attachAtRoot(native, trees)
        }
    }

    override fun close() = transport.close()

    /**
     * Reads one page: evaluates the extractor with the viewport set, and returns the tree it produced. A page
     * that cannot be read, or does not answer within the websocket timeout, is skipped with a warning.
     */
    private fun extract(page: PageTarget, script: String): TreeNode? {
        val d = page.description
        val expression = "$script; maestro.viewportX = ${d.screenX}; maestro.viewportY = ${d.screenY}; " +
            "maestro.viewportWidth = ${d.width}; maestro.viewportHeight = ${d.height}; " +
            "window.maestro.getContentDescription();"
        return try {
            transport.evaluateTree(page, expression)
        } catch (e: IOException) {
            LOGGER.warn("Skipping page ${page.socket} \"${page.title}\" ${page.url}", e)
            null
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(WebContentAugmenter::class.java)

        /**
         * Maestro's own DOM extractor, `maestro-web.js`: JavaScript evaluated in a browser page that returns the
         * page's elements as a tree of nodes with text, bounds and ids, but no element state. Used when the profile
         * sets no script.
         */
        internal val UPSTREAM_SCRIPT: String = Maestro::class.java.getResourceAsStream("/maestro-web.js")
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: error("Could not read the extractor script /maestro-web.js")
    }

}
