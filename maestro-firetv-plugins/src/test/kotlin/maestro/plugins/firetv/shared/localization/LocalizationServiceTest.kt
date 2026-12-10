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

package maestro.plugins.firetv.shared.localization

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Behaviour-level tests for [LocalizationService.translate].
 *
 * Where possible, we assert *what the returned regex matches*, not its literal
 * pattern string. [Regex.escape] wraps runs in `\Q…\E`, so exact pattern
 * comparisons are brittle. Match-based assertions survive escaping details
 * and keep the tests aligned with production behaviour (the regex is what a
 * downstream matcher actually consumes).
 */
class LocalizationServiceTest {

    // ── Worked-example smoke tests ────────────────────────────────────────────

    @Test
    fun `literal query — Home to Accueil`() {
        val map = mapOf("Home" to listOf("Accueil"))
        val regex = LocalizationService.translate(map, "Home")
        assertTrue(regex.matches("Accueil"))
        // Query itself is always in the alternation — the source-locale
        // form matches too, so tests still pass against unlocalized apps.
        assertTrue(regex.matches("Home"))
    }


    @Test
    fun `regex alternation — Find or Search`() {
        val map = mapOf(
            "Find" to listOf("Suchen"),
            "Search" to listOf("Suche"),
        )
        val regex = LocalizationService.translate(map, "Find|Search")
        assertTrue(regex.matches("Suchen"))
        assertTrue(regex.matches("Suche"))
        assertFalse(regex.matches("Something else"))
    }

    @Test
    fun `user regex against template key`() {
        val map = mapOf("%s, Profile Picker" to listOf("%s, Profilauswahl"))
        val regex = LocalizationService.translate(map, ".*, Profile Picker")
        assertTrue(regex.matches("Jonathan, Profilauswahl"))
        assertTrue(regex.matches(", Profilauswahl"))
        // Query is always included as an alternation branch, so the untranslated
        // source form also matches (helps for apps missing from the map).
        assertTrue(regex.matches("Jonathan, Profile Picker"))
    }

    @Test
    fun `substituted query against template key`() {
        val map = mapOf("%s, Profile Picker" to listOf("%s, Profilauswahl"))
        val regex = LocalizationService.translate(map, "Jonathan, Profile Picker")
        assertTrue(regex.matches("Jonathan, Profilauswahl"))
        // Query itself is always in the alternation.
        assertTrue(regex.matches("Jonathan, Profile Picker"))
        assertFalse(regex.matches("Alex, Profilauswahl"))
    }

    @Test
    fun `positional swap between source and target`() {
        val map = mapOf(
            "Season %1\$d, Episode %2\$d" to listOf("第%2\$dエピソード、シーズン%1\$d"),
        )
        val regex = LocalizationService.translate(map, "Season 5, Episode 4")
        assertTrue(regex.matches("第4エピソード、シーズン5"))
        assertFalse(regex.matches("第5エピソード、シーズン4"))
    }

    @Test
    fun `identity fallback returns the query verbatim when nothing matches`() {
        val map = mapOf("Home" to listOf("Accueil"))
        val regex = LocalizationService.translate(map, "Nonexistent String")
        assertTrue(regex.matches("Nonexistent String"))
        // Identity fallback still respects the ignoreCase parameter.
        assertTrue(regex.matches("nonexistent string"))
    }

    // ── Placeholder variants ──────────────────────────────────────────────────

    @Test
    fun `bare %d captured from source and substituted into target`() {
        val map = mapOf("Level %d" to listOf("Niveau %d"))
        val regex = LocalizationService.translate(map, "Level 42")
        assertTrue(regex.matches("Niveau 42"))
        assertFalse(regex.matches("Niveau 43"))
    }

    @Test
    fun `bare %s captured from source and substituted into target`() {
        val map = mapOf("Hello %s" to listOf("Bonjour %s"))
        val regex = LocalizationService.translate(map, "Hello World")
        assertTrue(regex.matches("Bonjour World"))
    }

    @Test
    fun `bare %f captured from source and substituted into target`() {
        val map = mapOf("Rating %f" to listOf("Note %f"))
        val regex = LocalizationService.translate(map, "Rating 4.5")
        assertTrue(regex.matches("Note 4.5"))
    }

    @Test
    fun `bare %c captured from source and substituted into target`() {
        val map = mapOf("Letter %c" to listOf("Lettre %c"))
        val regex = LocalizationService.translate(map, "Letter A")
        assertTrue(regex.matches("Lettre A"))
    }

    @Test
    fun `bare %b captured as true or false`() {
        val map = mapOf("Enabled %b" to listOf("Activé %b"))
        val regexTrue = LocalizationService.translate(map, "Enabled true")
        assertTrue(regexTrue.matches("Activé true"))
        val regexFalse = LocalizationService.translate(map, "Enabled false")
        assertTrue(regexFalse.matches("Activé false"))
    }

    @Test
    fun `precision qualifier on positional %f is accepted`() {
        val map = mapOf("Price %1\$.2f" to listOf("Prix %1\$.2f"))
        val regex = LocalizationService.translate(map, "Price 19.99")
        assertTrue(regex.matches("Prix 19.99"))
    }

    @Test
    fun `bare source with positional target — order preserved`() {
        val map = mapOf("Ep %d of %d" to listOf("Épisode %1\$d de %2\$d"))
        val regex = LocalizationService.translate(map, "Ep 3 of 12")
        assertTrue(regex.matches("Épisode 3 de 12"))
    }

    @Test
    fun `positional source with bare target — order preserved`() {
        val map = mapOf("Season %1\$d Ep %2\$d" to listOf("S%d E%d"))
        val regex = LocalizationService.translate(map, "Season 5 Ep 4")
        assertTrue(regex.matches("S5 E4"))
    }

    @Test
    fun `percent literal is preserved via %% escape`() {
        val map = mapOf("Battery %1\$d%%" to listOf("Batterie %1\$d%%"))
        val regex = LocalizationService.translate(map, "Battery 80%")
        assertTrue(regex.matches("Batterie 80%"))
        assertFalse(regex.matches("Batterie 80"))
    }

    @Test
    fun `multiple %s captures split at the earliest boundary`() {
        val map = mapOf("%s and %s" to listOf("%s et %s"))
        val regex = LocalizationService.translate(map, "foo and bar and baz")
        assertTrue(regex.matches("foo et bar and baz"))
        assertFalse(regex.matches("foo and bar et baz"))
    }

    @Test
    fun `%b target wildcard does not bleed past its placeholder in alternation`() {
        val map = mapOf("Enabled %b" to listOf("Activé %b"))
        val regex = LocalizationService.translate(map, "Enabled true")
        assertTrue(regex.matches("Activé true"))
        assertFalse(regex.matches("false"))
    }

    @Test
    fun `out-of-range positional falls back to type-appropriate wildcard`() {
        // Source has one bare %d capturing "5"; target references %2$d which
        // has no corresponding source capture → fallback to \d+ wildcard.
        val map = mapOf("Count %d" to listOf("Total %2\$d"))
        val regex = LocalizationService.translate(map, "Count 5")
        assertTrue(regex.matches("Total 5"))
        assertTrue(regex.matches("Total 999"))
        assertFalse(regex.matches("Total abc"))
    }

    // ── Case handling ─────────────────────────────────────────────────────────

    @Test
    fun `case-insensitive matching against source keys by default`() {
        val map = mapOf("Home" to listOf("Accueil"))
        val regex = LocalizationService.translate(map, "home")
        assertTrue(regex.matches("Accueil"))
        assertTrue(regex.matches("accueil"))
    }

    @Test
    fun `ignoreCase=false enforces exact-case matching`() {
        val map = mapOf("Home" to listOf("Accueil"))
        val regex = LocalizationService.translate(map, "home", ignoreCase = false)
        // Falls to identity fallback (verbatim "home"), which won't match "Accueil".
        assertFalse(regex.matches("Accueil"))
        assertTrue(regex.matches("home"))
        assertFalse(regex.matches("Home"))
    }

    @Test
    fun `ignoreCase=false matches when case aligns exactly`() {
        val map = mapOf("Home" to listOf("Accueil"))
        val regex = LocalizationService.translate(map, "Home", ignoreCase = false)
        assertTrue(regex.matches("Accueil"))
        assertFalse(regex.matches("accueil"))
    }

    // ── Special regex chars in map keys and values ────────────────────────────

    @Test
    fun `dot in source key is treated literally under substituted-query direction`() {
        val map = mapOf("Sign in." to listOf("Connectez-vous."))
        // Query "Sign in." (as regex) matches key "Sign in." because '.' matches
        // any single character, including a literal '.'.
        val regex = LocalizationService.translate(map, "Sign in.")
        assertTrue(regex.matches("Connectez-vous."))
    }

    @Test
    fun `regex metachars in target value are escaped`() {
        val map = mapOf("Ready?" to listOf("Prêt(e)?"))
        val regex = LocalizationService.translate(map, "Ready?")
        assertTrue(regex.matches("Prêt(e)?"))
        // Ensure `(e)?` was escaped, not interpreted as an optional group.
        assertFalse(regex.matches("Prêt"))
        assertFalse(regex.matches("Prête"))
    }

    @Test
    fun `regex metachars around placeholder are escaped`() {
        val map = mapOf("Choose (%s)" to listOf("Sélectionnez [%s]"))
        val regex = LocalizationService.translate(map, "Choose (bright)")
        assertTrue(regex.matches("Sélectionnez [bright]"))
        assertFalse(regex.matches("Sélectionnez bright"))
    }

    @Test
    fun `backslash and dollar in captured value round-trip safely`() {
        val map = mapOf("Path: %s" to listOf("Chemin: %s"))
        val captured = """C:\Users\${'$'}HOME"""
        val regex = LocalizationService.translate(map, "Path: $captured")
        assertTrue(regex.matches("Chemin: $captured"))
    }

    // ── <br> normalisation ────────────────────────────────────────────────────

    @Test
    fun `br in target value normalises to whitespace-tolerant match`() {
        val map = mapOf("First name" to listOf("Prénom<br>obligatoire"))
        val regex = LocalizationService.translate(map, "First name")
        assertTrue(regex.matches("Prénom obligatoire"))
        assertTrue(regex.matches("Prénomobligatoire"))
        assertTrue(regex.matches("Prénom\nobligatoire"))
    }

    @Test
    fun `br self-closing variants both normalise`() {
        val slash = mapOf("A" to listOf("X<br/>Y"))
        val spaced = mapOf("A" to listOf("X<br />Y"))
        assertTrue(LocalizationService.translate(slash, "A").matches("X Y"))
        assertTrue(LocalizationService.translate(spaced, "A").matches("XY"))
    }

    @Test
    fun `br in source key survives round-trip through direction 2`() {
        val map = mapOf("Enter<br>PIN" to listOf("Entrez le NIP"))
        // Any whitespace between "Enter" and "PIN" in the query should still
        // resolve because the source key's <br> is treated as \s*.
        val regex = LocalizationService.translate(map, "Enter\nPIN")
        assertTrue(regex.matches("Entrez le NIP"))
    }

    // ── Multi-value alternation & dedup ───────────────────────────────────────

    @Test
    fun `multiple target values unioned via alternation`() {
        val map = mapOf("OK" to listOf("Ok", "D'accord"))
        val regex = LocalizationService.translate(map, "OK")
        assertTrue(regex.matches("Ok"))
        assertTrue(regex.matches("D'accord"))
    }

    @Test
    fun `duplicate target values are de-duped`() {
        val map = mapOf(
            "OK" to listOf("Ok", "Ok", "D'accord"),
            "Ok" to listOf("Ok"), // separate key aliasing same target
        )
        val regex = LocalizationService.translate(map, "OK")
        // The pattern string should contain "Ok" only once in the alternation.
        val alternationOccurrences = regex.pattern.split("|").count { it.contains("Ok") }
        assertEquals(1, alternationOccurrences, "Expected 'Ok' to appear once, got pattern: ${regex.pattern}")
    }

    @Test
    fun `regex alternation query unions target values across matched keys`() {
        val map = mapOf(
            "Yes" to listOf("Oui"),
            "No" to listOf("Non"),
        )
        val regex = LocalizationService.translate(map, "Yes|No")
        assertTrue(regex.matches("Oui"))
        assertTrue(regex.matches("Non"))
    }

    // ── Edge cases ────────────────────────────────────────────────────────────

    @Test
    fun `empty map falls through to identity`() {
        val regex = LocalizationService.translate(emptyMap(), "Anything")
        assertTrue(regex.matches("Anything"))
    }

    @Test
    fun `empty query falls through to identity`() {
        val map = mapOf("Home" to listOf("Accueil"))
        val regex = LocalizationService.translate(map, "")
        assertTrue(regex.matches(""))
    }

    @Test
    fun `malformed query regex flows through to direction 2 only`() {
        // "[oops" is not a valid regex → runCatching returns null → direction 1
        // is skipped. Direction 2 still runs; no source key matches, so we
        // fall through to identity.
        val map = mapOf("Home" to listOf("Accueil"))
        val regex = LocalizationService.translate(map, "[oops")
        assertTrue(regex.matches("[oops"))
    }

    @Test
    fun `malformed query regex still hits direction 2 when a template matches literally`() {
        val map = mapOf("Choose %s" to listOf("Sélectionnez %s"))
        // "[bad" is a malformed regex, but direction 2 treats the source key as
        // the regex and matches the literal query, capturing "[bad".
        val regex = LocalizationService.translate(map, "Choose [bad")
        assertTrue(regex.matches("Sélectionnez [bad"))
    }

    @Test
    fun `regex metachars in source key are escaped in direction 2`() {
        // Direction 2 compiles the source key as a regex, but non-placeholder
        // runs go through Regex.escape, so metachars are literal. A source key
        // of "a.b" therefore matches only the literal query "a.b", not "axb".
        val map = mapOf("a.b" to listOf("X.Y"))
        // Literal match should resolve.
        val literalHit = LocalizationService.translate(map, "a.b")
        assertTrue(literalHit.matches("X.Y"))
        // A different literal that would only match under regex-'.' semantics
        // should not resolve — falls through to identity.
        val miss = LocalizationService.translate(map, "axb")
        assertTrue(miss.matches("axb"))
        assertFalse(miss.matches("X.Y"))
    }

    @Test
    fun `multi-line target value with newline is preserved`() {
        // Real map data can carry `\n` in target values (translator-inserted
        // line breaks). These must survive verbatim so the resolver can find
        // them in uiautomator dumps.
        val map = mapOf("Warning" to listOf("Attention\nRisque"))
        val regex = LocalizationService.translate(map, "Warning")
        assertTrue(regex.matches("Attention\nRisque"))
    }

    @Test
    fun `long target value stays performant`() {
        val long = "α".repeat(500)
        val map = mapOf("K" to listOf(long))
        val regex = LocalizationService.translate(map, "K")
        assertTrue(regex.matches(long))
    }

    @Test
    fun `prefix source key does not cross-match a longer key`() {
        val map = mapOf(
            "READ" to listOf("Lire"),
            "READY" to listOf("Prêt"),
        )
        val regex = LocalizationService.translate(map, "READ")
        assertTrue(regex.matches("Lire"))
        assertFalse(regex.matches("Prêt"))
    }

    // ── Whitespace-tolerant key matching ──────────────────────────────────────

    @Test
    fun `regex query matches whitespace-collapsed source key`() {
        // "Add to Watchlist.*" would fail to match "Add to\nWatchlist" verbatim
        // (space is literal, `.` doesn't cross `\n`). The D1 collapsed-key retry
        // catches it.
        val map = mapOf("Add to\nWatchlist" to listOf("Ajouter à\nListe"))
        val regex = LocalizationService.translate(map, "Add to Watchlist.*")
        assertTrue(regex.matches("Ajouter à\nListe"))
    }

    @Test
    fun `single-line query matches two-line source key`() {
        // Real-world case: launcher ships "Add to\nWatchlist" for the two-line
        // button variant. A caller writing the single-line form still resolves.
        val map = mapOf("Add to\nWatchlist" to listOf("Ajouter à\nListe de favoris"))
        val regex = LocalizationService.translate(map, "Add to Watchlist")
        assertTrue(regex.matches("Ajouter à\nListe de favoris"))
    }

    @Test
    fun `two-line query matches single-line source key`() {
        val map = mapOf("Add to Watchlist" to listOf("Ajouter à la liste"))
        val regex = LocalizationService.translate(map, "Add to\nWatchlist")
        assertTrue(regex.matches("Ajouter à la liste"))
    }

    @Test
    fun `query matches when both source and query differ only in whitespace runs`() {
        val map = mapOf("Add to\nWatchlist" to listOf("Ajouter à\nListe"))
        val regex = LocalizationService.translate(map, "Add\nto\nWatchlist")
        assertTrue(regex.matches("Ajouter à\nListe"))
    }

    @Test
    fun `whitespace-normalized match unions target values from both keys`() {
        // Both variants coexist in the map with different translations; the
        // resolver unions all target values.
        val map = mapOf(
            "Add to Watchlist" to listOf("Ajouter à la liste de favoris"),
            "Add to\nWatchlist" to listOf("Ajouter à\nListe de favoris", "Ajouter à la Liste de favoris"),
        )
        val regex = LocalizationService.translate(map, "Add to Watchlist")
        assertTrue(regex.matches("Ajouter à la liste de favoris"))
        assertTrue(regex.matches("Ajouter à\nListe de favoris"))
        assertTrue(regex.matches("Ajouter à la Liste de favoris"))
    }

    @Test
    fun `target values preserve embedded newlines verbatim`() {
        // Whitespace-tolerant KEY matching does not relax target values.
        val map = mapOf("Warning" to listOf("Line1\nLine2"))
        val regex = LocalizationService.translate(map, "Warning")
        assertTrue(regex.matches("Line1\nLine2"))
        assertFalse(regex.matches("Line1 Line2")) // literal space, not \n
    }

    @Test
    fun `whitespace normalization does not conflate unrelated keys`() {
        // "Ready to" and "Ready\nto" collapse to the same normalized form;
        // "Cancel" does not. The query should only pick up the two related
        // translations, not "Annuler".
        val map = mapOf(
            "Ready to" to listOf("Prêt à"),
            "Ready\nto" to listOf("Prêt\nà"),
            "Cancel"    to listOf("Annuler"),
        )
        val regex = LocalizationService.translate(map, "Ready to")
        assertTrue(regex.matches("Prêt à"))
        assertTrue(regex.matches("Prêt\nà"))
        assertFalse(regex.matches("Annuler"))
    }

    @Test
    fun `whitespace-normalized match with placeholder substitutes correctly`() {
        // Key has \n between placeholder and static text; query is single-line
        // with a value. Substitution must still bind the captured value.
        val map = mapOf("Hello\n%s" to listOf("Bonjour\n%s"))
        val regex = LocalizationService.translate(map, "Hello World")
        assertTrue(regex.matches("Bonjour\nWorld"))
    }

    @Test
    fun `whitespace normalization covers non-ASCII whitespace (NBSP)`() {
        // French typography places NO-BREAK SPACE (U+00A0) before `?`, `!`, `:`
        // and inside guillemets; Android `strings-fr.xml` ships those NBSPs
        // literally. `\s` in default Java/Kotlin regex is ASCII-only, so we use
        // the Unicode `White_Space` property — a NBSP here must collapse the
        // same way a regular space does.
        val map = mapOf("Are you ready" to listOf("Es-tu\u00A0prêt"))
        val regex = LocalizationService.translate(map, "Are\u00A0you\u00A0ready")
        assertTrue(regex.matches("Es-tu\u00A0prêt"))
    }

    @Test
    fun `same target from multiple keys deduped to a single alternation branch`() {
        val map = mapOf(
            "cancel" to listOf("Annuler"),
            "Cancel" to listOf("Annuler"),
        )
        val regex = LocalizationService.translate(map, "cancel")
        // With ignoreCase=true, both keys match "cancel"; the two identical
        // "Annuler" targets should collapse to a single branch.
        assertEquals(
            1,
            regex.pattern.split("|").count { it.contains("Annuler") },
            "Expected one 'Annuler' branch, got pattern: ${regex.pattern}",
        )
    }
}
