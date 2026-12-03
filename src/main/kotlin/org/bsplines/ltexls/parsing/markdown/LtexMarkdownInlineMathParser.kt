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
    if ((inlineParser.peek() == '$') && (inlineParser.peek(1) != ' ')) {
      val input: BasedSequence = inlineParser.input
      val matcher: Matcher? = inlineParser.matcher(MATH_PATTERN)

      if (matcher != null) {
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
    // The math is matched with [\s\S]*?, a single character class, which
    // java.util.regex repeats without recursion. It was (?:.|\n)*?, a group of
    // alternatives, which takes one level of recursion per character, so a "$"
    // that nothing closes in a paragraph of a few kilobytes overflowed the
    // stack. Unlike ".", [\s\S] also matches "\r", so math spans a CRLF line
    // break as it spans an LF one.
    private val MATH_PATTERN =
      Pattern.compile(
        "\\$([^ ]|[^ ][\\s\\S]*?[^ ])(?<!\\\\)(?:\\\${2,}|\\$(?![0-9]))",
      )
  }
}
