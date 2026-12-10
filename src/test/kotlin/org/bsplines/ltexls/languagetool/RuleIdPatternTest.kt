/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuleIdPatternTest {
  @Test
  fun testMatchesAny() {
    val entries: Set<String> = setOf("UPPERCASE_SENTENCE_START", "QB_NEW_*_PUNCTUATION_*", "AI_*")

    assertTrue(RuleIdPattern.matchesAny(entries, "UPPERCASE_SENTENCE_START"))
    assertTrue(RuleIdPattern.matchesAny(entries, "AI_DE_GGEC_REPLACEMENT_OTHER"))
    assertTrue(
      RuleIdPattern.matchesAny(entries, "QB_NEW_DE_OTHER_ERROR_IDS_MISSING_PUNCTUATION_COMMA"),
    )

    // An entry without `*` matches only the whole ID, and `*` only where it stands.
    assertFalse(RuleIdPattern.matchesAny(entries, "UPPERCASE_SENTENCE_START_2"))
    assertFalse(RuleIdPattern.matchesAny(entries, "QB_NEW_DE_OTHER_ERROR_IDS_MISSING_VERB"))
    assertFalse(RuleIdPattern.matchesAny(entries, "XAI_DE"))
    assertFalse(RuleIdPattern.matchesAny(entries, null))
  }

  // Only the entries without `*` are passed to LanguageTool before the check.
  @Test
  fun testSelectRuleIds() {
    assertEquals(
      setOf("UPPERCASE_SENTENCE_START", "EN_QUOTES"),
      RuleIdPattern.selectRuleIds(
        setOf("UPPERCASE_SENTENCE_START", "QB_NEW_*", "EN_QUOTES", "AI_*"),
      ),
    )
    assertEquals(emptySet(), RuleIdPattern.selectRuleIds(setOf("QB_NEW_*")))
  }
}
