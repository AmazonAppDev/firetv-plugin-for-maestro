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

package maestro.plugins.sdk.logs.vega

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import maestro.Driver
import maestro.Maestro
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

class VegaLogsClientTest {

    /**
     * A Vega shell around a fake journald. `cat-config` prints [config] plus every size drop-in written so far (unless
     * [appliesDropIn] is false), and each restart gives journald a new PID (unless [restarts] is false). A command
     * starting with [failsOn] still runs, then throws as if the connection dropped before its reply. [commands]
     * records every call except `id -u`, which answers [uid].
     */
    private class Device(
        private var config: String,
        appliesDropIn: Boolean = true,
        restarts: Boolean = true,
        failsOn: String? = null,
        uid: String = "0",
    ) {
        val commands = mutableListOf<String>()
        private var pid = 100
        val driver: Driver = mockk(relaxed = true) {
            every { shell(any(), any()) } answers {
                val cmd = firstArg<String>()
                if (cmd == "id -u") return@answers "$uid\n"
                commands += cmd
                val reply = when {
                    cmd.startsWith("SYSTEMD_PAGER=cat systemd-analyze cat-config") -> config
                    cmd.contains("RuntimeMaxFileSize=") -> {
                        val size = """RuntimeMaxFileSize=(\d+K)""".toRegex().find(cmd)!!.groupValues[1]
                        if (appliesDropIn) config += "\n# $DROP_IN\n[Journal]\nRuntimeMaxFileSize=$size\n"
                        ""
                    }
                    cmd == "rm -f $DROP_IN" -> { config = config.substringBefore("\n# $DROP_IN"); "" }
                    cmd == "systemctl show -p MainPID --value systemd-journald" -> "$pid\n"
                    cmd.startsWith("systemctl restart systemd-journald") -> { if (restarts) pid++; "" }
                    else -> ""
                }
                if (failsOn != null && cmd.startsWith(failsOn)) throw IOException("connection lost")
                reply
            }
        }
        val client = VegaLogsClient(Maestro(driver))

        /** [commands] as step names. */
        fun steps() = commands.map { cmd ->
            when {
                cmd.startsWith("SYSTEMD_PAGER=cat") -> "read config"
                cmd.contains("SmackProcessLabel=") -> "add label"
                cmd.startsWith("rm -f $SMACK_DROP_IN") -> "remove label"
                cmd == "rm -f $DROP_IN" -> "remove size"
                cmd.contains("RuntimeMaxFileSize=") -> "write size"
                cmd.startsWith("systemctl show -p MainPID") -> "read pid"
                cmd.startsWith("systemctl restart") -> "restart"
                else -> cmd
            }
        }
    }

    private companion object {
        const val DROP_IN = "/run/systemd/journald.conf.d/zz-maestro-log-buffer.conf"
        const val SMACK_DROP_IN = "/run/systemd/system/systemd-journald.service.d/zz-maestro-smack.conf"

        /** A device's journald config: the main file's 2M is overridden by the image's 1M drop-in. */
        fun stockConfig(readKMsg: String?) = buildString {
            append("# /etc/systemd/journald.conf\n[Journal]\n#Storage=auto\nRuntimeMaxFileSize=2M\n")
            if (readKMsg != null) append("ReadKMsg=$readKMsg\n")
            append("\n# /etc/systemd/journald.conf.d/dropin_journald.conf\n[Journal]\nRuntimeMaxFileSize=1M\n")
        }
    }

    @Test
    fun `getBufferSize reads the last RuntimeMaxFileSize in any unit`() {
        assertThat(Device(stockConfig(readKMsg = "no")).client.getBufferSize()).isEqualTo(1024)
        assertThat(Device("[Journal]\nRuntimeMaxFileSize=16384K\n").client.getBufferSize()).isEqualTo(16384)
        assertThat(Device("[Journal]\nRuntimeMaxFileSize=1G\n").client.getBufferSize()).isEqualTo(1024 * 1024)
        assertThat(Device("[Journal]\nRuntimeMaxFileSize=1048576\n").client.getBufferSize()).isEqualTo(1024)
        assertThat(Device("[Journal]\nRuntimeMaxFileSize=1M\n#RuntimeMaxFileSize=8M\n").client.getBufferSize())
            .isEqualTo(1024)
    }

    @Test
    fun `getBufferSize explains a config that sets no size`() {
        val error = assertThrows<RuntimeException> { Device("[Journal]\n#RuntimeMaxFileSize=\n").client.getBufferSize() }

        assertThat(error).hasMessageThat().contains("journald's config sets no RuntimeMaxFileSize")
    }

    @Test
    fun `setBufferSize labels journald only for the restart when it reads kernel messages`() {
        val device = Device(stockConfig(readKMsg = "yes"))

        device.client.setBufferSize(16384)

        assertThat(device.steps()).containsExactly(
            "read config", "add label", "write size", "read pid", "restart", "remove label", "read pid", "read config",
        ).inOrder()
        assertThat(device.commands[1]).contains("SmackProcessLabel=System::Privileged")
        assertThat(device.client.getBufferSize()).isEqualTo(16384)
    }

    @Test
    fun `setBufferSize writes no label when journald doesn't read kernel messages`() {
        val device = Device(stockConfig(readKMsg = "no"))

        device.client.setBufferSize(16384)

        assertThat(device.steps()).containsExactly(
            "read config", "write size", "read pid", "restart", "read pid", "read config",
        ).inOrder()
    }

    @Test
    fun `setBufferSize labels journald when the config doesn't set ReadKMsg`() {
        // ReadKMsg defaults to yes.
        val device = Device(stockConfig(readKMsg = null))

        device.client.setBufferSize(16384)

        assertThat(device.steps()).containsAtLeast("add label", "restart", "remove label").inOrder()
    }

    @Test
    fun `setBufferSize leaves journald alone when the size already matches`() {
        val device = Device(stockConfig(readKMsg = "yes"))

        device.client.setBufferSize(1024)

        assertThat(device.steps()).containsExactly("read config")
    }

    @Test
    fun `setBufferSize throws and removes its drop-in when journald keeps its PID`() {
        val device = Device(stockConfig(readKMsg = "no"), restarts = false)

        val error = assertThrows<RuntimeException> { device.client.setBufferSize(16384) }

        assertThat(error).hasMessageThat().contains("journald didn't restart")
        assertThat(device.steps().last()).isEqualTo("remove size")
        assertThat(device.client.getBufferSize()).isEqualTo(1024)
    }

    @Test
    fun `setBufferSize puts an earlier drop-in's size back when journald keeps its PID`() {
        val earlierSet = "\n# $DROP_IN\n[Journal]\nRuntimeMaxFileSize=16384K\n"
        val device = Device(stockConfig(readKMsg = "no") + earlierSet, restarts = false)

        assertThrows<RuntimeException> { device.client.setBufferSize(4096) }

        assertThat(device.client.getBufferSize()).isEqualTo(16384)
    }

    @Test
    fun `setBufferSize restores its drop-in and removes the label when the size write's reply is lost`() {
        val device = Device(stockConfig(readKMsg = "yes"), failsOn = "mkdir -m 755 -p /run/systemd/journald.conf.d")

        assertThrows<IOException> { device.client.setBufferSize(16384) }

        assertThat(device.steps()).containsExactly(
            "read config", "add label", "write size", "remove size", "remove label",
        ).inOrder()
        assertThat(device.client.getBufferSize()).isEqualTo(1024)
    }

    @Test
    fun `setBufferSize restores its drop-in when the restart is lost before journald restarts`() {
        val device = Device(stockConfig(readKMsg = "no"), restarts = false, failsOn = "systemctl restart")

        assertThrows<IOException> { device.client.setBufferSize(16384) }

        assertThat(device.steps()).containsExactly(
            "read config", "write size", "read pid", "restart", "read pid", "remove size",
        ).inOrder()
        assertThat(device.client.getBufferSize()).isEqualTo(1024)
    }

    @Test
    fun `setBufferSize keeps its drop-in when journald restarted but the reply was lost`() {
        val device = Device(stockConfig(readKMsg = "no"), failsOn = "systemctl restart")

        assertThrows<IOException> { device.client.setBufferSize(16384) }

        assertThat(device.steps()).doesNotContain("remove size")
        assertThat(device.client.getBufferSize()).isEqualTo(16384)
    }

    @Test
    fun `setBufferSize throws when the size doesn't take`() {
        val device = Device(stockConfig(readKMsg = "no"), appliesDropIn = false)

        val error = assertThrows<RuntimeException> { device.client.setBufferSize(16384) }

        assertThat(error).hasMessageThat().contains("1024 KB after setting 16384 KB")
    }

    @Test
    fun `setBufferSize explains that it needs root and changes nothing without it`() {
        val device = Device(stockConfig(readKMsg = "yes"), uid = "5000")

        val error = assertThrows<UnsupportedOperationException> { device.client.setBufferSize(16384) }

        assertThat(error).hasMessageThat().contains("needs a root shell")
        assertThat(device.steps()).containsExactly("read config")
    }

    @Test
    fun `setBufferSize rejects sizes outside 512 KB to 32 MB without touching the device`() {
        val device = Device(stockConfig(readKMsg = "yes"))

        assertThrows<IllegalArgumentException> { device.client.setBufferSize(511) }
        assertThrows<IllegalArgumentException> { device.client.setBufferSize(32 * 1024 + 1) }
        assertThat(device.commands).isEmpty()
    }
}
