/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceholderRestorerTest {
  // Source: `Then \ref{a}--\ref{b} and $y$ hold.`, where the two references are
  // one markup part with the plain text `Dummy1--Dummy2`.
  private val placeholders: List<AnnotatedTextFragment.Placeholder> =
    listOf(
      AnnotatedTextFragment.Placeholder(
        5,
        21,
        "\\ref{a}--\\ref{b}",
        "Dummy1--Dummy2",
        listOf("Dummy1", "Dummy2"),
      ),
      AnnotatedTextFragment.Placeholder(26, 29, "\$y\$", "Dummy3", listOf("Dummy3")),
    )

  @Test
  fun testSuggestionThatSeparatesPlaceholdersIsDropped() {
    assertEquals(
      listOf("then \\ref{a}--\\ref{b}"),
      PlaceholderRestorer.restoreInReplacements(
        listOf("then Dummy1--Dummy2", "then Dummy1, Dummy2"),
        placeholders,
        0,
        21,
        "Then Dummy1--Dummy2",
      ),
    )
  }

  @Test
  fun testSuggestionWithPlaceholderOutsideMatchIsDropped() {
    // The match covers `hold` only; `Dummy3` stands for `$y$` before it, so
    // restoring it would write `$y$` a second time.
    assertEquals(
      listOf("holds"),
      PlaceholderRestorer.restoreInReplacements(
        listOf("holds", "Dummy3 holds"),
        placeholders,
        30,
        34,
        "hold",
      ),
    )
  }

  // LanguageTool Premium reads `Ina353 kHz` as the number 353 and suggests
  // `Ina353 at 353 kHz`: applying it would write `353` into the source.
  @Test
  fun testSuggestionWithPlaceholderNumberIsDropped() {
    val kilohertz: List<AnnotatedTextFragment.Placeholder> =
      listOf(
        AnnotatedTextFragment.Placeholder(0, 13, "\$\\omega=60\$~", "Ina353", listOf("Ina353")),
      )

    assertEquals(
      listOf("\$\\omega=60\$~ kHz."),
      PlaceholderRestorer.restoreInReplacements(
        listOf("Ina353 at 353 kHz", "Ina353 kHz."),
        kilohertz,
        0,
        17,
        "Ina353 kHz",
      ),
    )

    // A number that the matched text holds outside the placeholder may stay.
    assertEquals(
      listOf("\$\\omega=60\$~ and 353 Hz,"),
      PlaceholderRestorer.restoreInReplacements(
        listOf("Ina353 and 353 Hz,"),
        kilohertz,
        0,
        21,
        "Ina353 and 353 Hz",
      ),
    )
  }

  @Test
  fun testMessageRestoresEveryPlaceholder() {
    assertEquals(
      "Did you mean 'Then \\ref{a}--\\ref{b} and \$y\$ holds'?",
      PlaceholderRestorer.restore(
        "Did you mean 'Then Dummy1--Dummy2 and Dummy3 holds'?",
        placeholders,
      ),
    )
  }
}
