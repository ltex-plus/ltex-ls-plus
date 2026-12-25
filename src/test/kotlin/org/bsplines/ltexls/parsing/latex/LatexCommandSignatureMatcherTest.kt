/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing.latex

import kotlin.test.Test
import kotlin.test.assertEquals

class LatexCommandSignatureMatcherTest {
  private fun findMatches(
    matcher: LatexCommandSignatureMatcher,
    code: String,
  ): List<Pair<Int, Int>> {
    matcher.startMatching(code, emptySet())
    return generateSequence { matcher.findNextMatch() }.map { Pair(it.fromPos, it.toPos) }.toList()
  }

  @Test
  fun testFindsEachCommand() {
    val matcher =
      LatexCommandSignatureMatcher(
        listOf(LatexCommandSignature("\\foo{}"), LatexCommandSignature("\\bar{}")),
      )
    assertEquals(
      listOf(Pair(2, 9), Pair(17, 24)),
      findMatches(matcher, "a \\foo{b} \\other \\bar{c}\n% \\foo{d}\n"),
    )
  }

  @Test
  fun testWithoutCommandSignatures() {
    assertEquals(
      emptyList(),
      findMatches(LatexCommandSignatureMatcher(emptyList()), "a \\foo{b}"),
    )
  }
}
