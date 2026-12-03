/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing.markdown

object MarkdownAnnotatedTextBuilderDefaults {
  val DEFAULT_MARKDOWN_NODE_SIGNATURES: List<MarkdownNodeSignature> =
    listOf(
      MarkdownNodeSignature("AutoLink", MarkdownNodeSignature.Action.Dummy),
      MarkdownNodeSignature("Code", MarkdownNodeSignature.Action.Dummy),
      MarkdownNodeSignature("CodeBlock"),
      MarkdownNodeSignature("FencedCodeBlock"),
      MarkdownNodeSignature("GitLabInlineMath", MarkdownNodeSignature.Action.Dummy),
      MarkdownNodeSignature("IndentedCodeBlock"),
      MarkdownNodeSignature("LtexMarkdownDisplayMath"),
      MarkdownNodeSignature("LtexMarkdownInlineMath", MarkdownNodeSignature.Action.Dummy),
      MarkdownNodeSignature("TableSeparator"),
    )

  // Markdown-family languages in which `$...$` and `$$...$$` are not parsed as
  // TeX math unless ltex.markdown.math is true. MDX has math only with a plugin
  // such as remark-math, and a `$` in it is mostly a dollar sign: a price such as
  // `$9.99/mo` would otherwise open math that runs to the next `$` not followed
  // by a digit, and the prose in between would not be checked.
  val CODE_LANGUAGE_IDS_WITHOUT_MATH: Set<String> = setOf("mdx")
}
