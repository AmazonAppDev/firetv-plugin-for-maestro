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

package maestro.plugins.sdk.media.android

import com.google.common.truth.Truth.assertThat
import maestro.plugins.sdk.media.PlaybackState
import org.junit.jupiter.api.Test

/**
 * Unit tests for the shell output parsers and the video state rule used by [AndroidMediaClient].
 *
 * Fixtures are trimmed from real Fire OS 8 and 14 output. Kept behaviour-oriented: assert on the
 * parsed result rather than regex details.
 */
class AndroidMediaParsersTest {

    // ── uidFromPmList ─────────────────────────────────────────────────────────

    @Test
    fun `uidFromPmList reads the uid of the package`() {
        val output = "package:com.example.video uid:10351"

        assertThat(AndroidMediaParsers.uidFromPmList(output, "com.example.video")).isEqualTo(10351)
    }

    @Test
    fun `uidFromPmList ignores a package that only shares the name prefix`() {
        // `pm list packages -U <pkg>` filters by substring, so longer names can come back too.
        val output = """
            package:com.example.video.kids uid:10400
            package:com.example.video uid:10351
        """.trimIndent()

        assertThat(AndroidMediaParsers.uidFromPmList(output, "com.example.video")).isEqualTo(10351)
        assertThat(AndroidMediaParsers.uidFromPmList("package:com.example.video.kids uid:10400", "com.example.video"))
            .isNull()
    }

    @Test
    fun `uidFromPmList returns null when the package isn't installed`() {
        assertThat(AndroidMediaParsers.uidFromPmList("", "com.example.video")).isNull()
    }

    // ── pidsForUid ────────────────────────────────────────────────────────────

    @Test
    fun `pidsForUid returns every process of the uid`() {
        val ps = """
              PID   UID NAME
                1     0 init
            27687 10145 com.amazon.tv.launcher
            10156 10351 com.example.video
            10190 10351 com.example.video:media
        """.trimIndent()

        assertThat(AndroidMediaParsers.pidsForUid(ps, 10351)).containsExactly(10156, 10190)
        assertThat(AndroidMediaParsers.pidsForUid(ps, 10999)).isEmpty()
    }

    // ── sessionState ──────────────────────────────────────────────────────────

    // Fire OS 14 prints the state by name; VideoApp's session sits after another app's.
    private val mediaSessionFireOs14 = """
        Sessions Stack - have 2 sessions:
          com.amazon.tv.launcher/Launcher (userId=0)
            ownerPid=27687, ownerUid=10145, userId=0
            package=com.amazon.tv.launcher
            state=PlaybackState {state=PAUSED(2), position=0, buffered position=0, speed=0.0, updated=1, actions=0, custom actions=[], active item id=-1, error=null}
          VideoApp (userId=0)
            ownerPid=10156, ownerUid=10351, userId=0
            package=com.example.video
            active=true
            state=PlaybackState {state=PLAYING(3), position=1178, buffered position=0, speed=1.0, updated=272530810, actions=55, custom actions=[], active item id=-1, error=null}
    """.trimIndent()

    @Test
    fun `sessionState reads the Fire OS 14 named form for the app's own session`() {
        assertThat(AndroidMediaParsers.sessionState(mediaSessionFireOs14, "com.example.video")).isEqualTo(3)
        assertThat(AndroidMediaParsers.sessionState(mediaSessionFireOs14, "com.amazon.tv.launcher")).isEqualTo(2)
    }

    @Test
    fun `sessionState reads the Fire OS 7 and 8 numeric form`() {
        val output = """
            package=com.example.music
            state=PlaybackState {state=3, position=46689, buffered position=0, speed=1.0, updated=1, actions=0, custom actions=[], active item id=-1, error=null}
        """.trimIndent()

        assertThat(AndroidMediaParsers.sessionState(output, "com.example.music")).isEqualTo(3)
    }

    @Test
    fun `sessionState takes the first, most recent, session of the package`() {
        val output = """
            package=com.example.video
            state=PlaybackState {state=PAUSED(2), position=23103, buffered position=0, speed=0.0, updated=1, actions=53, custom actions=[], active item id=-1, error=null}
            package=com.example.video
            state=PlaybackState {state=PLAYING(3), position=0, buffered position=0, speed=1.0, updated=1, actions=55, custom actions=[], active item id=-1, error=null}
        """.trimIndent()

        assertThat(AndroidMediaParsers.sessionState(output, "com.example.video")).isEqualTo(2)
    }

    @Test
    fun `sessionState returns null when the app has no session`() {
        assertThat(AndroidMediaParsers.sessionState(mediaSessionFireOs14, "com.example.tvapp")).isNull()
    }

    // ── videoDecoderPids ──────────────────────────────────────────────────────

    // `dumpsys media.resource_manager` while VideoApp (pid 10156) played: a video decoder, an encoder
    // that carries the same video-codec type, an audio codec, and a pid in the override section.
    private val resourceManager = """
        ResourceManagerService: 0xb4000079a8c05950
          Policies:
            SupportsMultipleSecureCodecs: true
          Processes:
            Pid: 896
            Priority: -900
            Pid: 10156
            Priority: 0
              Client:
                Id: 1998172896
                Name: c2.android.av1.decoder
                Resources:
                  non-secure-codec/video-codec:[]:1
                  battery/video-codec:[]:1
            Pid: 13009
            Priority: 0
              Client:
                Id: 1998172897
                Name: c2.android.avc.encoder
                Resources:
                  non-secure-codec/video-codec:[]:1
            Pid: 13100
            Priority: 0
              Client:
                Id: 1998172898
                Name: c2.android.aac.decoder
                Resources:
                  non-secure-codec/audio-codec:[]:1
          Process Pid override:
            Pid: 20000
                  secure-codec/video-codec:[]:1
          Events logs (most recent at top):
    """.trimIndent()

    @Test
    fun `videoDecoderPids counts video decoders only`() {
        assertThat(AndroidMediaParsers.videoDecoderPids(resourceManager)).containsExactly(10156)
    }

    @Test
    fun `videoDecoderPids reads the Android 9 resource form and secure decoders`() {
        val output = """
            Processes:
              Pid: 4321
                Client:
                  Name: c2.android.hevc.decoder.secure
                  Resources:
                    secure-codec/video-codec:1
        """.trimIndent()

        assertThat(AndroidMediaParsers.videoDecoderPids(output)).containsExactly(4321)
    }

    @Test
    fun `videoDecoderPids returns nothing when no client holds a codec`() {
        assertThat(AndroidMediaParsers.videoDecoderPids("Processes:\n  Pid: 896\n  Priority: -900")).isEmpty()
    }

    // ── videoState ────────────────────────────────────────────────────────────

    @Test
    fun `videoState is stopped without a video decoder, whatever the session says`() {
        assertThat(AndroidMediaParsers.videoState(session = 3, player = false).first).isEqualTo(PlaybackState.STOPPED)
        assertThat(AndroidMediaParsers.videoState(session = null, player = false).first).isEqualTo(PlaybackState.STOPPED)
    }

    @Test
    fun `videoState follows the session while a video decoder is held`() {
        assertThat(AndroidMediaParsers.videoState(session = 3, player = true).first).isEqualTo(PlaybackState.PLAYING)
        assertThat(AndroidMediaParsers.videoState(session = 2, player = true).first).isEqualTo(PlaybackState.PAUSED)
    }

    @Test
    fun `videoState is unknown with a decoder but no usable session`() {
        assertThat(AndroidMediaParsers.videoState(session = null, player = true).first).isNull()
        assertThat(AndroidMediaParsers.videoState(session = 6, player = true).first).isNull()
    }

    // ── mediaPlayerStates / audioState ────────────────────────────────────────

    // `dumpsys audio` while VideoApp (uid 10351) played, with a UI-sound player of the same app and
    // another app's media player.
    private val dumpsysAudio = """
          AudioPlaybackConfiguration piid:295 deviceId:2 type:android.media.AudioTrack u/pid:10351/13469 state:started attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_MOVIE flags=0xA00 tags= bundle=null sessionId:209
          AudioPlaybackConfiguration piid:296 deviceId:2 type:android.media.SoundPool u/pid:10351/13469 state:paused attr:AudioAttributes: usage=USAGE_ASSISTANCE_SONIFICATION content=CONTENT_TYPE_SONIFICATION flags=0x0 tags= bundle=null sessionId:0
          AudioPlaybackConfiguration piid:180 deviceId:2 type:android.media.AudioTrack u/pid:10145/27687 state:paused attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_MUSIC flags=0x0 tags= bundle=null sessionId:113
    """.trimIndent()

    @Test
    fun `mediaPlayerStates returns only the app's media players`() {
        assertThat(AndroidMediaParsers.mediaPlayerStates(dumpsysAudio, 10351)).containsExactly("started")
        assertThat(AndroidMediaParsers.mediaPlayerStates(dumpsysAudio, 10145)).containsExactly("paused")
        assertThat(AndroidMediaParsers.mediaPlayerStates(dumpsysAudio, 10999)).isEmpty()
    }

    @Test
    fun `audioState is playing with any started player, else paused with any paused one`() {
        assertThat(AndroidMediaParsers.audioState(listOf("paused", "started")).first).isEqualTo(PlaybackState.PLAYING)
        assertThat(AndroidMediaParsers.audioState(listOf("paused")).first).isEqualTo(PlaybackState.PAUSED)
    }

    @Test
    fun `audioState is stopped without a started or paused player`() {
        assertThat(AndroidMediaParsers.audioState(emptyList()).first).isEqualTo(PlaybackState.STOPPED)
        assertThat(AndroidMediaParsers.audioState(listOf("stopped", "idle")).first).isEqualTo(PlaybackState.STOPPED)
    }
}
