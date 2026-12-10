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

package maestro.plugins.sdk.logs

/**
 * Logs client — the device's log buffer size.
 * Access via context.pluginsdk.logs
 *
 * - Android (Fire OS): logd's default ring buffers.
 * - Vega: journald's runtime journal file size.
 *
 * A size lasts until reboot. To restore it, set the value [getBufferSize] returned before.
 */
interface LogsClientInterface {

    companion object {
        /** Smallest size in KB; 512 on Vega. */
        const val MIN_BUFFER_SIZE_KB = 64

        /** Largest size in KB; 32 MB on Vega. Fire OS 6 also caps a buffer at 1/32 of RAM. */
        const val MAX_BUFFER_SIZE_KB = 256 * 1024
    }

    /**
     * Sets the log buffer size and checks that the device took it. Shrinking can drop existing lines, so set the size
     * before clearing logs.
     *
     * - Android: `logcat -G`.
     * - Vega: a journald drop-in under /run, then a journald restart and rotate. When journald reads kernel messages,
     *   the restarted journald runs with the SMACK label `System::Privileged` until it restarts again or the device
     *   reboots, so kernel messages keep reaching the journal. Setting the size back restarts it with the label again,
     *   so only a reboot brings back the default label. Needs a root shell: the Developer Mode Shell of user builds
     *   can't change the size.
     *
     * @param sizeKb New size in KB, from [MIN_BUFFER_SIZE_KB] to [MAX_BUFFER_SIZE_KB].
     * @throws IllegalArgumentException if [sizeKb] is out of range.
     * @throws UnsupportedOperationException on Vega when the shell isn't root and the size has to change.
     * @throws RuntimeException if the device doesn't take the new size.
     */
    fun setBufferSize(sizeKb: Int)

    /**
     * Returns the log buffer size in KB.
     *
     * - Android: the main buffer from `logcat -b main -g`, in whole MB from 1 MB up.
     * - Vega: the configured `RuntimeMaxFileSize`.
     *
     * @throws RuntimeException on Vega if journald's config sets no `RuntimeMaxFileSize` (every tested image sets it).
     */
    fun getBufferSize(): Int
}
