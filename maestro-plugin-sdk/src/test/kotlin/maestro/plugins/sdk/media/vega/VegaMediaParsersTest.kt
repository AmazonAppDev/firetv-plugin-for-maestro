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

package maestro.plugins.sdk.media.vega

import com.google.common.truth.Truth.assertThat
import maestro.plugins.sdk.media.PlaybackState
import org.junit.jupiter.api.Test

/**
 * Unit tests for the shell output parsers and the video state rule used by [VegaMediaClient].
 *
 * Fixtures are trimmed from real Vega output (`vlcm list`, `vlcm dump-state` on OS 2.0 and 2.1,
 * `graphicsutility -d`). Kept behaviour-oriented: assert on the parsed result rather than regex
 * details.
 */
class VegaMediaParsersTest {

    // ── findVlcmListEntry ─────────────────────────────────────────────────────

    private val vlcmList = """
        application                                      type      pid     id      state       lifespan       timeout container                               launch args
        com.example.launcher.main           I         981     1       NOT_VISIBLE PERMANENT      n/a     framework.slice/launcherbackground/981  <none>
        com.example.reader.service                 S         1500    2       READY       PERMANENT      n/a     framework.slice/essential/1500          <none>
        com.example.video.service                S         4700    8       READY       PERMANENT      n/a     framework.slice/service/4700            <none>
        com.example.video.main                   I         4750    4664    VISIBLE     PERMANENT      n/a     framework.slice/essential/4750          ?deeplink=https://youtu.be/Lq9Ie8Y5OZo
    """.trimIndent()

    @Test
    fun `findVlcmListEntry matches the exact component id`() {
        assertThat(VegaMediaParsers.findVlcmListEntry(vlcmList, "com.example.launcher.main"))
            .isEqualTo(VegaMediaParsers.VlcmEntry("com.example.launcher.main", 981, "NOT_VISIBLE"))
    }

    @Test
    fun `findVlcmListEntry matches a package by its UI component and skips its services`() {
        assertThat(VegaMediaParsers.findVlcmListEntry(vlcmList, "com.example.video"))
            .isEqualTo(VegaMediaParsers.VlcmEntry("com.example.video.main", 4750, "VISIBLE"))
    }

    @Test
    fun `findVlcmListEntry prefers the visible component when a package has several`() {
        val output = """
            com.example.app.settings                         I         5000    20      NOT_VISIBLE PERMANENT      n/a     framework.slice/essential/5000          <none>
            com.example.app.main                             I         5001    21      VISIBLE     PERMANENT      n/a     framework.slice/essential/5001          <none>
        """.trimIndent()

        assertThat(VegaMediaParsers.findVlcmListEntry(output, "com.example.app")?.id).isEqualTo("com.example.app.main")
    }

    @Test
    fun `findVlcmListEntry reads a row whose long id runs into the type column`() {
        val output = "com.amazon.firetv.some.very.long.component.mainI  4623    12      VISIBLE     PERMANENT      n/a     framework.slice/essential/4623          <none>"

        assertThat(VegaMediaParsers.findVlcmListEntry(output, "com.amazon.firetv.some.very.long.component.main"))
            .isEqualTo(VegaMediaParsers.VlcmEntry("com.amazon.firetv.some.very.long.component.main", 4623, "VISIBLE"))
    }

    @Test
    fun `findVlcmListEntry returns null when the app isn't running`() {
        assertThat(VegaMediaParsers.findVlcmListEntry(vlcmList, "com.example.partner")).isNull()
    }

    // ── mediaPlaybackActive ───────────────────────────────────────────────────

    @Test
    fun `mediaPlaybackActive reads the flag from graphicsutility`() {
        assertThat(VegaMediaParsers.mediaPlaybackActive("Media Playback Active: .................... 1")).isTrue()
        assertThat(VegaMediaParsers.mediaPlaybackActive("Media Playback Active: .................... 0")).isFalse()
    }

    @Test
    fun `mediaPlaybackActive finds the flag line in the full dump`() {
        // The flag line sits among the other compositor state lines; only it is read.
        val output = """
            Display 0: 1920x1080
            Media Playback Active: .................... 1
            Layer count: ................................ 3
        """.trimIndent()

        assertThat(VegaMediaParsers.mediaPlaybackActive(output)).isTrue()
    }

    @Test
    fun `mediaPlaybackActive is null when the line is missing or unreadable`() {
        assertThat(VegaMediaParsers.mediaPlaybackActive("")).isNull()
        assertThat(VegaMediaParsers.mediaPlaybackActive("Display 0: 1920x1080")).isNull()
        assertThat(VegaMediaParsers.mediaPlaybackActive("Media Playback Active: .................... ?")).isNull()
    }

    // ── videoState ────────────────────────────────────────────────────────────

    private val visible = VegaMediaParsers.VlcmEntry("com.example.video.main", 4750, "VISIBLE")

    @Test
    fun `videoState is stopped when the app isn't running or isn't visible`() {
        assertThat(VegaMediaParsers.videoState(null, playbackActive = false, playedBefore = false).first).isEqualTo(PlaybackState.STOPPED)
        assertThat(VegaMediaParsers.videoState(visible.copy(state = "NOT_VISIBLE"), playbackActive = false, playedBefore = true).first)
            .isEqualTo(PlaybackState.STOPPED)
    }

    @Test
    fun `videoState is playing while the visible app has media playback active`() {
        assertThat(VegaMediaParsers.videoState(visible, playbackActive = true, playedBefore = false).first).isEqualTo(PlaybackState.PLAYING)
    }

    @Test
    fun `videoState is paused when playback stops after the app was seen playing`() {
        assertThat(VegaMediaParsers.videoState(visible, playbackActive = false, playedBefore = true).first).isEqualTo(PlaybackState.PAUSED)
    }

    @Test
    fun `videoState is unknown when the app hasn't played yet`() {
        assertThat(VegaMediaParsers.videoState(visible, playbackActive = false, playedBefore = false).first).isNull()
    }

    @Test
    fun `videoState is unknown when the flag can't be read, even after playing`() {
        assertThat(VegaMediaParsers.videoState(visible, playbackActive = null, playedBefore = true).first).isNull()
    }

    // ── findAppInstance ───────────────────────────────────────────────────────

    // `vlcm dump-state` on Vega OS 2.0 while VideoApp played: the process block's own InstId line (no
    // `id:`), the app's UI instance with its sessions, and a background service of another app.
    private val dumpStatePlaying = """
        Process: 4750, Lib: /var/lib/pkgmgrd/packages/com.example.video/lib/armv7/libvideo.so, Prefix: , Running: true
            InstId: 4664, PendingTrigger: IDLE, CurrentState: VISIBLE, TargetState: VISIBLE, LaunchArgs: ?deeplink=https://youtu.be/Lq9Ie8Y5OZo, BackstackRole: FULL, DisplayId: 0
            InstId: 4664, id: com.example.video.main, state: FOREGROUND, type: I, ,
            App Session: [state: active, sessions: ({"audio-playback", "media-playback", "video-playback", "input-focus"})]
            User Engaged Session: {}
            InstId: 5121, id: com.example.partner.background_launch.service, state: BACKGROUND, type: S, persistent,
    """.trimIndent()

    private val videoPlaying = VegaMediaParsers.AppInstance(
        "com.example.video.main", "FOREGROUND", setOf("audio-playback", "media-playback", "video-playback", "input-focus"),
    )

    @Test
    fun `findAppInstance reads the app's UI instance and its sessions`() {
        assertThat(VegaMediaParsers.findAppInstance(dumpStatePlaying, "com.example.video")).isEqualTo(videoPlaying)
        assertThat(VegaMediaParsers.findAppInstance(dumpStatePlaying, "com.example.video.main")).isEqualTo(videoPlaying)
    }

    @Test
    fun `findAppInstance is null when the app has no UI instance`() {
        assertThat(VegaMediaParsers.findAppInstance(dumpStatePlaying, "com.example.partner")).isNull()
        assertThat(VegaMediaParsers.findAppInstance("", "com.example.video")).isNull()
    }

    @Test
    fun `findAppInstance has null sessions when the App Session line is missing`() {
        val output = "    InstId: 1, id: com.example.launcher.main, state: BACKGROUND, type: I, ,"

        assertThat(VegaMediaParsers.findAppInstance(output, "com.example.launcher")?.sessions).isNull()
    }

    // ── appSessions / audioState ──────────────────────────────────────────────

    // `vlcm dump-state` on a newer Vega OS 2.x build while VideoApp (pid 2030) played: InstId lines carry no `id:`,
    // and sessions are listed per process under `SessionStateManager:`.
    private val dumpStateSessionManager = """
        Process: 30939, Lib: /var/lib/pkgmgrd/packages/com.example.launcher_0/lib/armv7/lib.so, Prefix: , Running: true
            InstId: 132, PendingTrigger: IDLE, CurrentState: NOT_VISIBLE, TargetState: NOT_VISIBLE, LaunchArgs: <none>, BackstackRole: FULL, DisplayId: 0
        Process: 2030, Lib: /var/lib/pkgmgrd/packages/com.example.video_0/lib/armv7/libvideo.so, Prefix: , Running: true
            InstId: 212, PendingTrigger: IDLE, CurrentState: VISIBLE, TargetState: VISIBLE, LaunchArgs: ?deeplink=https://youtu.be/Lq9Ie8Y5OZo, BackstackRole: FULL, DisplayId: 0
        SessionStateManager:
          Config: mode=SessionBased, cpu_active_power_level=Normal, mrm_grace_period=Some(300ms)
          Aggregator refcounts: Cpu/Normal=1, Display/Normal=1
          Categorized PIDs: 21 (full list in RelationshipGraph dump)
          Power/session PIDs: 1
          PID 2030  category=Foreground  held=Normal
            sessions:
              - audio-playback
              - media-playback
              - video-playback
            engagement: none
            exceptions: none

        Launch delegate policy: disabled
        App Sessions:
        Session Pid: 2030, Input Source: 64, Bg Allowed: true, Session Manager Pid: 786
    """.trimIndent()

    @Test
    fun `appSessions reads the process's block under SessionStateManager`() {
        assertThat(VegaMediaParsers.appSessions(dumpStateSessionManager, "com.example.video", 2030))
            .containsExactly("audio-playback", "media-playback", "video-playback")
    }

    @Test
    fun `appSessions is empty for a process without a block under SessionStateManager`() {
        assertThat(VegaMediaParsers.appSessions(dumpStateSessionManager, "com.example.launcher", 30939)).isEmpty()
    }

    @Test
    fun `appSessions reads the App Session line when there is no SessionStateManager`() {
        assertThat(VegaMediaParsers.appSessions(dumpStatePlaying, "com.example.video", 4750)).isEqualTo(videoPlaying.sessions)
    }

    @Test
    fun `appSessions is null when neither lists the app's sessions`() {
        assertThat(VegaMediaParsers.appSessions("", "com.example.video", 4750)).isNull()
    }

    @Test
    fun `audioState follows the audio-playback and media-playback sessions`() {
        // Captured on VideoApp: playing, paused, then back on the app's browse screen.
        assertThat(VegaMediaParsers.audioState(visible, videoPlaying.sessions).first).isEqualTo(PlaybackState.PLAYING)
        assertThat(VegaMediaParsers.audioState(visible, setOf("media-playback", "input-focus")).first).isEqualTo(PlaybackState.PAUSED)
        assertThat(VegaMediaParsers.audioState(visible, setOf("input-focus")).first).isEqualTo(PlaybackState.STOPPED)
    }

    @Test
    fun `audioState is stopped when the app isn't running`() {
        assertThat(VegaMediaParsers.audioState(null, null).first).isEqualTo(PlaybackState.STOPPED)
    }

    @Test
    fun `audioState is unknown when the app's sessions aren't found`() {
        assertThat(VegaMediaParsers.audioState(visible, null).first).isNull()
    }
}
