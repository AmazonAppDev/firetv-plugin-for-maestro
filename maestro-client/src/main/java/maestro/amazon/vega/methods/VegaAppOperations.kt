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

package maestro.amazon.vega.methods

import maestro.MaestroException
import maestro.ViewHierarchy
import maestro.amazon.vega.VDAClient
import maestro.amazon.vega.VegaConstants
import maestro.amazon.vega.VegaShellUtils
import maestro.amazon.vega.sleepInterruptibly
import org.slf4j.LoggerFactory

/**
 * App lifecycle operations: launchApp, stopApp, killApp, openLink.
 */
class VegaAppOperations(
    private val vdaClient: VDAClient,
    private val ensureOpen: () -> Unit,
    private val fetchHierarchy: () -> ViewHierarchy
) {

    fun launchApp(appId: String, launchArguments: Map<String, Any>) {
        ensureOpen()
        VegaShellUtils.requireSafePackageId(appId)

        val preLaunchHierarchy = fetchHierarchy()
        val result = vdaClient.shell("vmsgr send orpheus://$appId")
        LOGGER.info("Launched $appId: $result")

        checkVmsgrOutput(result, appId)
        waitForAppTransition(preLaunchHierarchy)
    }

    /**
     * Waits for the app to transition from the pre-launch state.
     * Two phases: (1) wait for hierarchy to change, (2) wait for it to stabilize.
     */
    private fun waitForAppTransition(preLaunchHierarchy: ViewHierarchy) {
        val deadline = System.currentTimeMillis() + VegaConstants.Timing.APP_LAUNCH_TRANSITION_TIMEOUT_MS

        while (System.currentTimeMillis() < deadline) {
            val current = fetchHierarchy()
            if (current != preLaunchHierarchy) {
                waitForHierarchyToSettle(current, deadline)
                return
            }
            sleepInterruptibly(VegaConstants.Timing.SETTLE_POLL_INTERVAL_MS)
            if (Thread.currentThread().isInterrupted) return
        }
        LOGGER.warn("App transition not detected within timeout — proceeding anyway")
    }

    private fun waitForHierarchyToSettle(initialSnapshot: ViewHierarchy, deadline: Long) {
        var previous = initialSnapshot
        var consecutiveMatches = 0

        while (System.currentTimeMillis() < deadline) {
            sleepInterruptibly(VegaConstants.Timing.SETTLE_POLL_INTERVAL_MS)
            if (Thread.currentThread().isInterrupted) return

            val current = fetchHierarchy()
            if (current == previous) {
                consecutiveMatches++
                if (consecutiveMatches >= VegaConstants.Timing.SETTLE_CONSECUTIVE_MATCHES_REQUIRED) return
            } else {
                consecutiveMatches = 0
                previous = current
            }
        }
    }

    fun stopApp(appId: String) {
        ensureOpen()
        VegaShellUtils.requireSafePackageId(appId)
        vdaClient.shell("vlcm terminate-app --pkg-id $appId --force")
    }

    fun killApp(appId: String) {
        ensureOpen()
        VegaShellUtils.requireSafePackageId(appId)
        vdaClient.shell("vlcm terminate-app --pkg-id $appId")
    }

    fun openLink(link: String, appId: String?, autoVerify: Boolean, browser: Boolean) {
        ensureOpen()
        LOGGER.info("Opening link via vmsgr: $link")

        val preLaunchHierarchy = fetchHierarchy()
        // Quoted: deep links carry & and ? (the Vega docs quote them too).
        val result = vdaClient.shell("vmsgr send ${VegaShellUtils.singleQuote(link)}")
        checkVmsgrOutput(result, link)
        waitForAppTransition(preLaunchHierarchy)
    }

    private fun checkVmsgrOutput(output: String, appId: String) {
        if (output.contains("Failed to send message") || output.contains("Send Error")) {
            throw MaestroException.UnableToLaunchApp("vmsgr failed to launch $appId: $output")
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaAppOperations::class.java)
    }
}
