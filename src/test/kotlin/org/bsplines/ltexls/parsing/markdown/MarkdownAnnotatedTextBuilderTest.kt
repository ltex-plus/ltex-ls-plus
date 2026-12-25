/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing.markdown

import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilder
import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilderTest
import org.bsplines.ltexls.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownAnnotatedTextBuilderTest : CodeAnnotatedTextBuilderTest("markdown") {
  @Test
  fun testBasicMarkdown() {
    assertPlainText(
      """
      # Heading
      Paragraph with
      multiple lines and [link](example.com)

      """.trimIndent(),
      "Heading\nParagraph with multiple lines and link\n",
    )
    assertPlainText(
      "This is a  \r\ntest.\r\n",
      "This is a test.\n",
    )
    assertPlainText(
      """
      # This is a &copy; Test
      Another [day &ndash; another](example.com) sentence

      """.trimIndent(),
      "This is a \u00a9 Test\nAnother day \u2013 another sentence\n",
    )
    assertPlainText(
      "This is a test: `inline code`.\n\n```\ncode block\n```\n\nThis is another sentence.\n",
      "This is a test: Dummy0.\n\n\n\n\n\nThis is another sentence.\n",
    )
    val markdownNodes: MutableMap<String, String> = HashMap()
    markdownNodes["Code"] = "default"
    markdownNodes["FencedCodeBlock"] = "default"
    assertPlainText(
      "This is a test: `inline code`.\n\n```\ncode block\n```\n\nThis is another sentence.\n",
      "This is a test: inline code.\n\n\ncode block\n\n\nThis is another sentence.\n",
      Settings(_markdownNodes = markdownNodes),
    )
  }

  @Test
  fun testAngleBracketedLinkUrlWithSpaces() {
    // CommonMark allows spaces (and slashes) inside angle-bracketed link
    // destinations. The link text must replace the whole `[text](<url>)` so
    // surrounding punctuation does not leak into spell-checked text.
    assertPlainText(
      "- Quantum mechanics ([notes](<01 Lectures/Lecture notes 04 - Schroedinger equation.pdf>))\n",
      "Quantum mechanics (notes)\n",
    )
    assertPlainText(
      "See [the file](<path with spaces.pdf>) for details.\n",
      "See the file for details.\n",
    )
    // Windows-style backslash paths: backslashes before non-punctuation
    // characters are preserved literally per CommonMark, so the link parses.
    assertPlainText(
      "Open [the report](<C:\\Users\\My Documents\\report.pdf>) please.\n",
      "Open the report please.\n",
    )
  }

  @Test
  fun testDefinitionExtension() {
    assertPlainText(
      """
      Term1
      : Das ist die Definition von *Term1*.

      Term2

      : Das ist die erste Definition von *Term2*.
      : Das ist die zweite Definition von *Term2*.

      : Das ist die dritte Definition von *Term2*.

      """.trimIndent(),
      """
      Term1.
      Das ist die Definition von Term1.

      Term2.

      Das ist die erste Definition von Term2.
      Das ist die zweite Definition von Term2.

      Das ist die dritte Definition von Term2.

      """.trimIndent(),
    )
  }

  @Test
  fun testGitLabExtension() {
    assertPlainText(
      "This is a test: \$`E = mc^2`\$.\n\n```math\na^2 + b^2 = c^2\n```\n\nThis is another test.\n",
      "This is a test: Dummy0.\n\n\n\n\n\nThis is another test.\n",
    )
  }

  @Test
  fun testStrikethroughExtension() {
    assertPlainText(
      "This is a ~~test~~.\n",
      "This is a test.\n",
    )
  }

  @Test
  fun testTablesExtension() {
    assertPlainText(
      """
      This is a test.

      | First Column | Second Column |
      | ------------ | ------------- |
      | Interesting  | Super         |

      This is another sentence.

      """.trimIndent(),
      """
      This is a test.

      First Column Second Column

      Interesting Super

      This is another sentence.

      """.trimIndent(),
    )
  }

  @Test
  fun testYamlFrontMatterExtension() {
    assertPlainText(
      """
      ---
      # This is YAML front matter
      - test
      ---

      # Heading
      Test sentence

      """.trimIndent(),
      "\n\n\n\n\nHeading\nTest sentence\n",
    )
    assertPlainText(
      """
      ---
      test: This is a test.
      ---

      # Heading
      Test sentence

      """.trimIndent(),
      "\n\n\n\nHeading\nTest sentence\n",
    )
  }

  // The text in `\text{...}` of a formula, inline or displayed, is a label.
  @Test
  fun testMathTextIsLabel() {
    val code =
      "The speed \$v_\\text{max}\$ is high.\n\n" +
        "\$\$\nf = 1 \\quad \\text{for all \$x\$}\n\$\$\n"
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("markdown")
    builder.setSettings(Settings())
    assertEquals("The speed Dummy0 is high.\n\n\n\n\n", builder.addCode(code).build().plainText)
    assertEquals(
      listOf("max", "for all \$x\$"),
      builder.labels.map { code.substring(it.fromPos, it.toPos) },
    )
    assertEquals(listOf("max", "for all Ina1"), builder.labels.map { it.annotatedText.plainText })
  }

  // A placeholder in a label gets a number that no other placeholder has: the
  // formulas after it continue after the highest number in a label.
  @Test
  fun testPlaceholdersInLabelsAreNumberedOnce() {
    val code = "Use \$v_\\text{for all \\(x\\) and \\(z\\)}\$ and \$y\$ here.\n"
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("markdown")
    builder.setSettings(Settings())
    assertEquals("Use Dummy2 and Dummy3 here.\n", builder.addCode(code).build().plainText)
    assertEquals(
      listOf("for all Ina0 and Dummy1"),
      builder.labels.map { it.annotatedText.plainText },
    )
  }

  @Test
  fun testLtexMarkdownExtension() {
    assertPlainText(
      "This is ${"$"}a$, and this is ${"$"}b$.\n",
      "This is Dummy0, and this is Dummy1.\n",
    )
    assertPlainText(
      """
      This is a test: ${"$"}E =
      mc^2$.
      The book is $3, not $5.

      """.trimIndent(),
      "This is a test: Dummy0. The book is $3, not $5.\n",
    )
    // Math spans a CRLF line break as it spans an LF one.
    assertPlainText(
      "This is a test: ${"$"}E =\r\nmc^2$.\r\nThe book is $3, not $5.\r\n",
      "This is a test: Dummy0. The book is $3, not $5.\n",
    )
    assertPlainText(
      "Interesting: $1 \\$2 3$.\n",
      "Interesting: Dummy0.\n",
    )
    assertPlainText(
      "Interesting: $1 $2 3$.\n",
      "Interesting: $1 Dummy0.\n",
    )
    assertPlainText(
      """
      This is a test.

      ${"$"}$
      a^2 + b^2 = c^2

      ${"$"}$

      This is another test.

      """.trimIndent(),
      "This is a test.\n\n\n\n\n\n\nThis is another test.\n",
    )
    assertPlainText(
      """
      This is a test.

      ${'$'}${'$'}a^2 + b^2 = c^2${'$'}${'$'}

      This is another test.

      ${'$'}${'$'}
      E = mc^2
      ${'$'}${'$'}

      """.trimIndent(),
      "This is a test.\n\nDummy0\n\nThis is another test.\n\n\n\n\n",
    )
  }

  // A "$" opens inline math that no later "$" in the paragraph can close: a "$"
  // followed by a digit never closes math. Finding that out over a paragraph of
  // a few kilobytes overflowed the stack. The paragraph has no math in it.
  @Test
  fun testUnclosedInlineMathInLongParagraph() {
    val paragraph: String =
      "Plans start at $9.99/mo. " +
        "Each plan includes the same features as the one before it, and more. ".repeat(180) +
        "The free plan costs $0.\n"
    assertPlainText("# Pricing\n\n$paragraph", "Pricing\n\n$paragraph")
  }

  // Inline math must not contain a "$" that is not escaped, as in pandoc. A
  // price before a formula opens no math, so the text between them is checked.
  @Test
  fun testPricesBeforeInlineMath() {
    for (codeLanguageId: String in listOf("markdown", "mdx", "quarto", "rmd")) {
      assertPlainText(
        "The price is $9.99 and the formula is ${'$'}x$ here.\n",
        "The price is $9.99 and the formula is Dummy0 here.\n",
        codeLanguageId,
      )
      assertPlainText(
        "From $20 to $30, see ${'$'}x = 1$.\n",
        "From $20 to $30, see Dummy0.\n",
        codeLanguageId,
      )
    }

    // An escaped "$" stays inside the math, and an escaped backslash before the
    // closing "$" does not escape it.
    assertPlainText(
      "Prices such as ${'$'}\\$5 + y$ and ${'$'}a\\\\$ are math.\n",
      "Prices such as Dummy0 and Dummy1 are math.\n",
    )
    // A "$" that cannot close the math, because there is a space to its left,
    // means that there is no math, as with "$a $".
    assertPlainText(
      "Costs $9 or ${'$'}a ${'$'}b$ here.\n",
      "Costs $9 or ${'$'}a Dummy0 here.\n",
    )
    // A tab or a line break next to the inner side of a "$" counts as a space.
    assertPlainText(
      "Neither ${'$'}\tx$ nor ${'$'}x\n$ is math.\n",
      "Neither ${'$'}\tx$ nor ${'$'}x ${'$'} is math.\n",
    )
  }

  @Test
  fun testDictionaryMasking() {
    // Dictionary entries are masked over the assembled plain text, so a
    // multi-word entry matches even when the phrase is wrapped over a soft
    // line break (markup interpreted as a space).
    assertPlainText(
      """
      the GreenTeam
      Penciltest firm

      """.trimIndent(),
      "the GreenTeamPenciltest firm\n",
      Settings(_allDictionaries = mapOf(Pair("en-US", setOf("GreenTeam Penciltest")))),
    )
  }

  // With ltex.dollarMath false for a language, dollars are ordinary text there,
  // in Markdown and in its variants, and the other languages keep math.
  @Test
  fun testDollarMathOff() {
    val mdxOff = Settings(_dollarMath = mapOf("mdx" to false))
    val code = "The formula \$x\$ is here.\n\n\$\$\na^2\n\$\$\n\nEnd.\n"
    val withMath = "The formula Dummy0 is here.\n\n\n\n\n\nEnd.\n"

    assertPlainText(code, "The formula \$x\$ is here.\n\n\$\$ a^2 \$\$\n\nEnd.\n", "mdx", mdxOff)
    assertPlainText(code, withMath, "markdown", mdxOff)
    assertPlainText(code, withMath, "mdx")
  }
}
