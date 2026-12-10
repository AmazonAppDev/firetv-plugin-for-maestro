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

/**
 * What happens when the native tree offers no place for the browser pages (no `WebView` node and none of the
 * profile's anchors): the tree is returned unchanged, or the pages are attached beside it under a new root.
 */
enum class NoAnchorFallback { NATIVE_ONLY, ATTACH_AT_ROOT }

/**
 * Focus reported by the `android.webkit.WebView` nodes after a merge. `NATIVE`: as the device reports it.
 * `PAGE`: cleared when a merged page reports a focused element of its own, so the tree does not hold two
 * focused nodes (a device may keep the WebView node focused while the page has its own cursor). `PAGE` needs
 * an extractor script that reports `focused`; Maestro's bundled extractor does not.
 */
enum class WebViewFocus { NATIVE, PAGE }

/**
 * The settings a `configureWebContent` profile installs on the Fire TV driver: which browser pages to read, with
 * which extractor script, and how their elements are placed in the native view hierarchy. Any instance switches
 * the web content engine on; the driver holds `null` while no profile is installed.
 */
class WebContentConfig(
    /** Source of the extractor script evaluated in every page; `null` selects Maestro's bundled extractor, which reports no element state. */
    val script: String? = null,
    /** Abstract socket names scanned for DevTools endpoints besides `@webview_devtools_remote_*`. */
    val extraSockets: Set<String> = emptySet(),
    /** Only pages whose title matches one of these patterns are read; an empty list reads every page. */
    val includePages: List<Regex> = emptyList(),
    /** Whether pages whose DevTools description is blank are read too (some embedded browsers leave it blank). */
    val acceptBlankDescription: Boolean = false,
    /** Resource ids of native nodes under which the pages are injected when the tree has no `WebView` node; the first id of the list that the tree contains wins. */
    val anchors: List<String> = emptyList(),
    val fallback: NoAnchorFallback = NoAnchorFallback.NATIVE_ONLY,
    /** On merge, keep the native node's focused, selected, enabled, clickable and checked state over the extractor's. */
    val nativeStateWins: Boolean = false,
    /** On merge, copy the extracted state attributes into the typed node fields that selectors read. */
    val syncTypedState: Boolean = false,
    val webViewFocus: WebViewFocus = WebViewFocus.NATIVE,
    /** On merge, also fold an extracted element onto a zero-size native node with the same id (some embedded browsers report off-screen rows at `[0,0][0,0]`). */
    val foldOffScreenById: Boolean = false,
)
