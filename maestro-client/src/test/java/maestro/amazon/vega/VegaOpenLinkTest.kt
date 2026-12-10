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

package maestro.amazon.vega

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import maestro.TreeNode
import maestro.ViewHierarchy
import maestro.amazon.vega.methods.VegaAppOperations
import org.junit.jupiter.api.Test

class VegaOpenLinkTest {

    @Test
    fun `openLink quotes the link, so a deep link keeps its & and ? (the Vega docs quote them too)`() {
        val vda = mockk<VDAClient>(relaxed = true) { every { shell(any(), any()) } returns "Sending: x" }
        val home = ViewHierarchy(TreeNode(attributes = mutableMapOf("screen" to "home")))
        val app = ViewHierarchy(TreeNode(attributes = mutableMapOf("screen" to "app")))
        var reads = 0
        // The app's screen on the second read, with the thread interrupted, ends the launch wait at once.
        val ops = VegaAppOperations(vda, {}, { if (reads++ == 0) home else app.also { Thread.currentThread().interrupt() } })

        ops.openLink("amzns://apps/android?asin=B0&x=1;y", appId = null, autoVerify = false, browser = false)
        Thread.interrupted()

        verify { vda.shell("vmsgr send 'amzns://apps/android?asin=B0&x=1;y'", any()) }
    }
}
