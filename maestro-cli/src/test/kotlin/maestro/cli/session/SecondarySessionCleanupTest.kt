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

package maestro.cli.session

import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import maestro.Maestro
import maestro.device.Platform
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SecondarySessionCleanupTest {

    @BeforeEach
    fun setUp() {
        mockkObject(SessionStore)
        every { SessionStore.delete(any(), any()) } just Runs
        MaestroSessionManager.closeSecondarySessions()
    }

    @AfterEach
    fun tearDown() {
        MaestroSessionManager.closeSecondarySessions()
        unmockkObject(SessionStore)
    }

    @Test
    fun `sessions registered while others are being closed are each closed exactly once`() {
        val closes = ConcurrentHashMap<String, AtomicInteger>()
        fun session(id: String): MaestroSessionManager.SecondarySession {
            val maestro = mockk<Maestro>(relaxed = true)
            every { maestro.close() } answers { closes.getOrPut(id) { AtomicInteger() }.incrementAndGet() }
            return MaestroSessionManager.SecondarySession(maestro, id, Platform.ANDROID, mockk<ScheduledFuture<*>>(relaxed = true))
        }

        val registrars = 4
        val perRegistrar = 250
        val pool = Executors.newFixedThreadPool(registrars + 1)
        val start = CountDownLatch(1)
        val done = CountDownLatch(registrars)
        val failures = mutableListOf<Throwable>()
        repeat(registrars) { r ->
            pool.execute {
                start.await()
                try {
                    repeat(perRegistrar) { i -> MaestroSessionManager.registerSecondarySession(session("s-$r-$i")) }
                } catch (t: Throwable) {
                    synchronized(failures) { failures.add(t) }
                } finally {
                    done.countDown()
                }
            }
        }
        pool.execute {
            start.await()
            try {
                while (done.count > 0) MaestroSessionManager.closeSecondarySessions()
            } catch (t: Throwable) {
                synchronized(failures) { failures.add(t) }
            }
        }
        start.countDown()
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue()
        pool.shutdown()
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue()
        MaestroSessionManager.closeSecondarySessions()

        assertThat(failures).isEmpty()
        assertThat(closes.keys).hasSize(registrars * perRegistrar)
        assertThat(closes.values.map { it.get() }.toSet()).containsExactly(1)
    }
}
