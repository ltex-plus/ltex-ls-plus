/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DummyGeneratorTest {
  // Every numbered placeholder that the generator returns is one that
  // NUMBERED_DUMMY_REGEX recognizes, in every language and form.
  @Test
  fun testRegexMatchesEveryNumberedPlaceholder() {
    val languages = listOf("en-US", "de-DE", "fr", "sv", "es", "nl", "pl", "it")
    val flags = listOf(false, true)

    for (language: String in languages) {
      for (
      (plural: Boolean, vowel: Boolean, premium: Boolean) in
      flags.flatMap { p -> flags.flatMap { v -> flags.map { Triple(p, v, it) } } }
      ) {
        for (citation: Boolean in flags) {
          val placeholder: String =
            DummyGenerator
              .getInstance(plural = plural, vowel = vowel, citation = citation)
              .generate(language, 7, languageToolPremium = premium)
          assertTrue(
            !placeholder.contains("7") || DummyGenerator.NUMBERED_DUMMY_REGEX.matches(placeholder),
            "$placeholder ($language, plural=$plural, citation=$citation)",
          )
        }
      }
    }
  }

  @Test
  fun testRegexStringEscapesSpecialCharacters() {
    assertEquals(
      "(?:(?:Dummy|Ina|KiloTango|Jimmy-|Dummy-|Maniquí-|Dummy\\+|Atrapa-|Dumma-|Maniquíes-|" +
        "Dummy's\\+)[0-9]+|\\[[0-9]+(?:, [0-9]+)?\\])",
      DummyGenerator.NUMBERED_DUMMY_REGEX_STRING,
    )
  }
}
