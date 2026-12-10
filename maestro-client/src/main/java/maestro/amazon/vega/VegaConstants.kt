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

import maestro.KeyCode

/**
 * Constants for Vega device operations.
 * Command-layer constants (Alexa, Performance, Oobe, Navigation) are excluded —
 * those belong in the plugin layer.
 */
object VegaConstants {
    object Ports {
        const val AUTOMATION_TOOLKIT_PORT = 8383
    }

    /**
     * The Automation Toolkit's enable file: the device starts the toolkit while it exists. The Vega docs (Set Up
     * Testing with Appium) enable the toolkit with `vda shell "touch /tmp/automation-toolkit.enable"`. Files in /tmp
     * don't survive a reboot, so the CLI creates it again whenever the toolkit doesn't answer.
     */
    const val AT_ENABLE_FILE = "/tmp/automation-toolkit.enable"

    /** Creates [AT_ENABLE_FILE], as the Vega docs do. */
    const val AT_ENABLE_CMD = "touch $AT_ENABLE_FILE"

    /**
     * Starts AT via systemd as a fallback: where the enable file can't be created, and once when the
     * enable file is there but AT doesn't answer. `--no-block` returns immediately instead of waiting for the start
     * job; it only works where the shell may use systemctl (rooted images).
     */
    const val AT_START_CMD = "systemctl start --no-block automation-toolkit.service"

    /**
     * Directory of the device log recording that the Fire TV plugin's clearLogs starts where journalctl is missing.
     * Shell output of commands that name it is device log lines, which [VDAClient] never copies into the CLI's log.
     */
    const val LOG_CAPTURE_PREFIX = "/tmp/maestro-log-capture"

    /** Read VegaOS release info to detect device type and build variant */
    const val OS_RELEASE_CMD = "cat /etc/os-release"

    /**
     * Probe for a touchscreen: counts direct-input (INPUT_PROP_DIRECT) panels backed by a real driver.
     * Touchscreen devices use coordinate touch via the Automation Toolkit; other Vega devices keep the D-pad path.
     */
    const val TOUCHSCREEN_PROBE_CMD =
        """awk 'BEGIN{RS=""} /B: PROP=2/ && !/P: Phys=\n/ {n++} END{print n+0}' /proc/bus/input/devices"""

    /** Automation Toolkit JSON-RPC method for a coordinate tap. Params: {x, y}. */
    const val CLICK_COORDINATE_METHOD = "clickCoordinate"

    /** Automation Toolkit JSON-RPC method for a coordinate swipe/hold. Params: {x1, y1, x2, y2, interval, version}. */
    const val SWIPE_COORDINATE_METHOD = "swipeCoordinate"

    /** Required `version` field for coordinate touch calls. */
    const val COORDINATE_TOUCH_VERSION = 1

    /** Default swipe/scroll duration (ms) when the caller does not specify one. */
    const val DEFAULT_SWIPE_DURATION_MS = 400L

    /** The Automation Toolkit interpolates a coordinate swipe every this many pixels and sleeps `interval` µs after each point. */
    const val SWIPE_STEP_PX = 10

    /**
     * Automation Toolkit JSON-RPC method that captures the screen and returns the image base64-encoded (PNG). No file
     * is written on the device, so it needs no root, unlike a capture tool writing to a protected path.
     */
    const val SCREENSHOT_RPC_METHOD = "takeScreenshot"

    /** Press a button via inputd-cli. Append key code as argument. */
    const val BUTTON_PRESS_CMD = "inputd-cli button_press"

    /**
     * Inject text via inputd-cli. Append the text as a single shell-quoted argument.
     *
     * AT's `setText` is not an alternative: a Vega hierarchy exposes no editable node for it to write
     * to, so it returns false on every screen. Shelling out matches Android (`input text`).
     */
    const val SEND_TEXT_CMD = "inputd-cli send_text"

    /** inputd-cli echoes this when it accepts a `send_text`. Any other output means nothing was typed. */
    const val SEND_TEXT_ACK_PREFIX = "Injecting Text:"

    object Timing {
        const val SERVICE_START_POLL_INTERVAL_MS = 2000L
        const val SERVICE_START_MAX_ATTEMPTS = 45

        /** Polls kept when the start command failed: time for a toolkit enabled just before the run to come up. */
        const val SERVICE_START_FAILED_GRACE_ATTEMPTS = 5
        const val FOCUS_WAIT_TIMEOUT_MS = 1000L

        /** Max time to wait for keyboard to appear before inputText (ms). */
        const val KEYBOARD_READY_TIMEOUT_MS = 5000L
        const val FOCUS_POLL_INTERVAL_MS = 50L
        const val BUTTON_PRESS_DELAY_MS = 300L  // Matches button delay in AndroidDriver
        const val UI_SETTLE_DELAY_MS = 300L

        /** Default timeout for AT reconnection when no remaining budget is provided (ms). */
        const val DEFAULT_RECONNECT_TIMEOUT_MS = 20_000L

        /** Maximum hierarchy comparison polls when no explicit timeout is given. */
        const val SETTLE_MAX_POLLS = 10

        /** Sleep between hierarchy comparison polls (ms). */
        const val SETTLE_POLL_INTERVAL_MS = 200L

        /** Consecutive identical hierarchy snapshots required to declare app settled after launch. */
        const val SETTLE_CONSECUTIVE_MATCHES_REQUIRED = 12

        /** Pixel-diff threshold for waitUntilScreenIsStatic (fraction 0–1). */
        const val SCREENSHOT_DIFF_THRESHOLD = 0.005

        /** Max time to wait for the app to launch and settle after vmsgr send (ms). */
        const val APP_LAUNCH_TRANSITION_TIMEOUT_MS = 10_000L
    }

    object VDATimeouts {
        const val SHELL_COMMAND_SECONDS = 30L
        const val PORT_FORWARD_SECONDS = 10L
        const val PORT_FORWARD_REMOVE_SECONDS = 5L
        const val FILE_TRANSFER_SECONDS = 60L
        const val WAIT_FOR_DEVICE_SECONDS = 120L

        /** How long a shell command waits for a device that vda lost before running again (see VDAClient). */
        const val LOST_DEVICE_WAIT_SECONDS = 20L
        const val WAIT_FOR_DISCONNECT_SECONDS = 30L
        const val DEVICE_LIST_SECONDS = 10L
    }

    object JsonRPCTimeouts {
        const val CONNECT_SECONDS = 30L
        const val READ_SECONDS = 60L
        const val WRITE_SECONDS = 30L
    }

    object Display {
        const val DEFAULT_WIDTH = 1920
        const val DEFAULT_HEIGHT = 1080
    }

    object Input {
        const val LONG_PRESS_DURATION_MS = 3000L
        const val ERASE_KEY_DELAY_MS = 50L
    }

    object Retry {
        const val MAX_RETRIES = 2
        const val RETRY_DELAY_MS = 500L
    }

    object Validation {
        private const val SEGMENT = "[a-zA-Z][a-zA-Z0-9_]*"
        val PACKAGE_ID_PATTERN = Regex("^$SEGMENT(?:\\.$SEGMENT)+$")
    }

    object XmlPatterns {
        val KEYBOARD_INDICATOR_PATTERN = Regex(
            """(?i)(?:class="[^"]*(?:keyboard|inputmethod|input_method)[^"]*"|keyboardKey|On-screen Keyboard)""",
            RegexOption.IGNORE_CASE
        )
    }

    object KeyCodes {
        // Vega uses Linux input subsystem codes: /usr/include/linux/input-event-codes.h
        const val ENTER = 28
        const val BACKSPACE = 14
        const val BACK = 158
        const val HOME = 172
        const val DPAD_UP = 103
        const val DPAD_DOWN = 108
        const val DPAD_LEFT = 105
        const val DPAD_RIGHT = 106
        const val DPAD_CENTER = 96
        const val PLAY_PAUSE = 164
        const val STOP = 128
        const val NEXT = 163
        const val PREVIOUS = 165
        const val REWIND = 168
        const val FAST_FORWARD = 208
        const val MENU = 139
        const val POWER = 116
    }
}
