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

package maestro.amazon

/**
 * Amazon device key codes — the complete set of keys available across
 * Amazon platforms (Fire TV, Vega, and future devices).
 *
 * This enum is a pure name registry. Each driver maintains its own
 * integer mapping for the keys it supports. Keys not mapped by a
 * driver throw UnsupportedOperationException when pressed.
 *
 * Includes all keys from the open-source KeyCode enum (for parity)
 * plus Amazon-specific keys (Netflix, Prime Video, Mute, Guide, etc.)
 * that cannot be added to the open-source enum.
 */
enum class AmazonKeyCode {
    // ── Standard keys (parity with open-source KeyCode) ──
    ENTER,
    BACKSPACE,
    BACK,
    VOLUME_UP,
    VOLUME_DOWN,
    HOME,
    LOCK,
    ESCAPE,
    TAB,
    POWER,

    // ── D-pad / Remote navigation ──
    REMOTE_UP,
    REMOTE_DOWN,
    REMOTE_LEFT,
    REMOTE_RIGHT,
    REMOTE_CENTER,

    // ── Media controls ──
    REMOTE_PLAY_PAUSE,
    REMOTE_STOP,
    REMOTE_NEXT,
    REMOTE_PREVIOUS,
    REMOTE_REWIND,
    REMOTE_FAST_FORWARD,

    // ── Remote system navigation ──
    REMOTE_SYSTEM_NAVIGATION_UP,
    REMOTE_SYSTEM_NAVIGATION_DOWN,
    REMOTE_BUTTON_A,
    REMOTE_BUTTON_B,
    REMOTE_MENU,

    // ── TV input ──
    TV_INPUT,
    TV_INPUT_HDMI_1,
    TV_INPUT_HDMI_2,
    TV_INPUT_HDMI_3,

    // ── Amazon-specific keys (not in open-source KeyCode) ──
    // Add new keys here as needed. Each driver maps only the subset it supports.

    // ── TV controls ──
    CHANNEL_UP,
    CHANNEL_DOWN,
    REMOTE_TV,
    REMOTE_GUIDE,
    REMOTE_TELETEXT,
    REMOTE_PROG_RED,
    REMOTE_PROG_GREEN,
    REMOTE_PROG_YELLOW,
    REMOTE_PROG_BLUE,
    NUMPAD_0,
    NUMPAD_1,
    NUMPAD_2,
    NUMPAD_3,
    NUMPAD_4,
    NUMPAD_5,
    NUMPAD_6,
    NUMPAD_7,
    NUMPAD_8,
    NUMPAD_9,
    ;

    companion object {
        private val BY_NAME = values().associateBy { it.name }

        /**
         * Resolves a key name string to an AmazonKeyCode.
         * Case-insensitive, supports both "Remote Dpad Up" style (spaces replaced
         * with underscores) and direct enum names like "REMOTE_UP".
         *
         * @return The matching AmazonKeyCode, or null if not found
         */
        fun getByName(name: String): AmazonKeyCode? {
            val normalized = name.trim().uppercase().replace(" ", "_")
            BY_NAME[normalized]?.let { return it }

            // Handle "Remote Dpad Up" → "REMOTE_UP" and "Remote Media Play Pause" → "REMOTE_PLAY_PAUSE"
            // style category infixes from YAML descriptions.
            val yamlNormalized = normalized
                .replace("REMOTE_DPAD_", "REMOTE_")
                .replace("REMOTE_MEDIA_", "REMOTE_")
                .replace("_RED_BUTTON", "_PROG_RED")
                .replace("_GREEN_BUTTON", "_PROG_GREEN")
                .replace("_YELLOW_BUTTON", "_PROG_YELLOW")
                .replace("_BLUE_BUTTON", "_PROG_BLUE")
            BY_NAME[yamlNormalized]?.let { return it }

            return null
        }
    }
}
