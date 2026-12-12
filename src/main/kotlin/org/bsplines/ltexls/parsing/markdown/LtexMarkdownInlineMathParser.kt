/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing.markdown

import com.vladsch.flexmark.parser.InlineParser
import com.vladsch.flexmark.parser.InlineParserExtension
import com.vladsch.flexmark.parser.InlineParserExtensionFactory
import com.vladsch.flexmark.parser.LightInlineParser
import com.vladsch.flexmark.util.sequence.BasedSequence
import java.util.regex.Matcher
import java.util.regex.Pattern

class LtexMarkdownInlineMathParser(
  private val inlineParser: LightInlineParser?,
) : InlineParserExtension {
  class Factory : InlineParserExtensionFactory {
    override fun getAfterDependents(): Set<Class<*>>? = null

    override fun getCharacters(): CharSequence = "$"

    override fun getBeforeDependents(): Set<Class<*>>? = null

    override fun apply(lightInlineParser: LightInlineParser): InlineParserExtension =
      LtexMarkdownInlineMathParser(lightInlineParser)

    override fun affectsGlobalScope(): Boolean = false
  }

  override fun finalizeDocument(inlineParser: InlineParser) {
  }

  override fun finalizeBlock(inlineParser: InlineParser) {
  }

  override fun parse(inlineParser: LightInlineParser): Boolean {
    if (inlineParser.peek() == '$') {
      val input: BasedSequence = inlineParser.input
      // The math must start at this "$". LightInlineParser.matcher would search
      // on with find(), and when this "$" opens no math, it would take the next
      // math in the paragraph, with the text before it.
      val matcher: Matcher = MATH_PATTERN.matcher(input).region(inlineParser.index, input.length)

      if (matcher.lookingAt()) {
        inlineParser.index = matcher.end()
        inlineParser.flushTextNode()
        val openingMarker: BasedSequence = input.subSequence(matcher.start(), matcher.start(1))
        val closingMarker: BasedSequence = input.subSequence(matcher.end(1), matcher.end())

        val inlineMath =
          LtexMarkdownInlineMath(
            openingMarker,
            openingMarker.baseSubSequence(openingMarker.endOffset, closingMarker.startOffset),
            closingMarker,
          )

        inlineParser.block.appendChild(inlineMath)
        return true
      }
    }

    return false
  }

  companion object {
    // Inline math follows pandoc's rule: the opening "$" must not be followed by
    // whitespace, the closing "$" must not follow whitespace and must not be
    // followed by a digit, and the math must not contain a "$" that is not
    // escaped with a backslash. So the first "$" that is not escaped either
    // closes the math or, if it cannot, means that there is no math: in
    // "costs $9.99 and $x$", "$9.99" opens nothing, and "$x$" is math. Math in a
    // paragraph may also be opened with "$$", as in "$$a^2 + b^2 = c^2$$".
    //
    // The math is matched with a possessive *+, so java.util.regex neither
    // backtracks nor takes one level of recursion per character: a "$" that
    // nothing closes in a long paragraph does not overflow the stack
    // (ltex-plus/ltex-ls-plus#235).
    private val MATH_PATTERN =
      Pattern.compile(
        "\\$\\$?((?:[^\\s$\\\\]|\\\\[\\s\\S])(?:[^$\\\\]|\\\\[\\s\\S])*+)(?<!\\s)" +
          "(?:\\\${2,}|\\$(?![0-9]))",
      )
  }
}
