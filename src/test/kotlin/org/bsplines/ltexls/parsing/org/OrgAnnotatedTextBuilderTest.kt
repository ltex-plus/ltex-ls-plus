/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing.org

import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilder
import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilderTest
import org.bsplines.ltexls.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Suppress("LargeClass")
class OrgAnnotatedTextBuilderTest : CodeAnnotatedTextBuilderTest("org") {
  @Test
  fun testHeadlinesAndSections() {
    assertPlainText(
      "* \n\n" +
        """
        ** DONE

        *** This is a test

        **** TODO [#A] COMMENT Another test :tag:a2%:

        **** TODO [#A] Final test :tag:a2%:

        """.trimIndent(),
      "\n\n\n\n\n\n\n\n\nThis is a test\n\n\n\n\n\n\nFinal test\n\n",
    )
  }

  @Test
  fun testAffiliatedKeywords() {
    assertPlainText(
      """
      This is a test.

      #+HEADER: test
      #+NAME: some-name
      Second sentence.

        #+ATTR_foo01_bar: BOOM
      Final sentence.

      """.trimIndent(),
      "This is a test.\n\n\n\nSecond sentence.\n\n\nFinal sentence.\n",
    )
  }

  @Test
  fun testCaptions() {
    assertPlainText(
      """
      This is a test.
      #+CAPTION: A short caption.
      This is another test.

      """.trimIndent(),
      "This is a test.\nA short caption.\nThis is another test.\n",
    )
    assertPlainText(
      """
      This is a test.
      #+CAPTION[short]: A longer caption description.
      This is another test.

      """.trimIndent(),
      "This is a test.\nA longer caption description.\nThis is another test.\n",
    )
    assertPlainText(
      "This is a test.\n#+CAPTION: A caption with *bold* and [[https://example.com][a link]].\n",
      "This is a test.\nA caption with bold and a link.\n",
    )
    assertPlainText(
      "#+CAPTION[short alt]: Here is an example [code] with square brackets in it.\n",
      "Here is an example [code] with square brackets in it.\n",
    )
  }

  @Test
  fun testCenterBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_CENTER
      Contents.
      #+END_CENTER
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nContents.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testQuoteBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_QUOTE
      Contents.
      #+END_QUOTE
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nContents.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testCustomBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_FOOBAR
      Contents.
      #+END_FOOBAR
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nContents.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testCommentBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_COMMENT
      Contents.
      #+END_COMMENT
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testExampleBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_EXAMPLE
      Contents.
      #+END_EXAMPLE
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testExportBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_EXPORT
      Contents.
      #+END_EXPORT
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testSourceBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_SRC
      Contents.
      #+END_SRC
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testUnclosedElements() {
    // Org parses an opening line without a closing line as an ordinary line.
    assertPlainText(
      "This is a test.\n#+BEGIN_SRC python\nx = 1\n\nThis is another test.\n",
      "This is a test.\n\nx = 1\n\nThis is another test.\n",
    )
    assertPlainText(
      "This is a test.\n:PROPERTIES:\nThis is another test.\n",
      "This is a test.\n\nThis is another test.\n",
    )
    assertPlainText(
      "This is a test.\n\\begin{equation}\nThis is another test.\n",
      "This is a test.\n\nThis is another test.\n",
    )
    // The closing line must come before the next headline.
    assertPlainText(
      "This is a test.\n#+BEGIN_SRC\nContents.\n* Headline\n#+END_SRC\nThis is another test.\n",
      "This is a test.\n\nContents.\n\nHeadline\n\n\nThis is another test.\n",
    )
  }

  @Test
  fun testClosingLines() {
    // A block ends only at the closing line with its own name.
    assertPlainText(
      """
      This is a test.
      #+BEGIN_SRC org
      #+BEGIN_QUOTE
      Contents.
      #+END_QUOTE
      More contents.
      #+END_SRC
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
    // A LaTeX environment may end after text on its closing line.
    assertPlainText(
      "This is a test.\n\\begin{equation}\n  x = 1 \\end{equation}\nThis is another test.\n",
      "This is a test.\n\nThis is another test.\n",
    )
    // A closing line without an opening line is markup.
    assertPlainText(
      "This is a test.\n#+END_SRC\n:END:\nThis is another test.\n",
      "This is a test.\n\n\nThis is another test.\n",
    )
  }

  @Test
  fun testVerseBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN_VERSE
      Contents.
      #+END_VERSE
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nContents.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testDrawers() {
    assertPlainText(
      """
      This is a test.
      :TEST_DRAWER:
      Contents.
      :END:
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nContents.\n\nThis is another test.\n",
    )
    assertPlainText(
      """
      This is a test.
      :PROPERTIES:
      Contents.
      :END:
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testDynamicBlocks() {
    assertPlainText(
      """
      This is a test.
      #+BEGIN: test-block :abc
      Contents.
      #+END:
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nContents.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testFootnotes() {
    assertPlainText(
      """
      This is a test.
      [fn:1] Contents.
      This is another test.

      """.trimIndent(),
      "This is a test.\nContents.\nThis is another test.\n",
    )
  }

  @Test
  fun testLists() {
    assertPlainText(
      """
      1. Test 1.
      2. [X] Test 2.
         - Test tag :: Test 3.

      """.trimIndent(),
      "\nTest 1.\n\n\nTest 2.\n\n\nTest tag\nTest 3.\n\n",
    )
    // Org accepts letter bullets only when org-list-allow-alphabetical is set,
    // which is off by default.
    assertPlainText(
      "A. Smith wrote this.\nB.\n",
      "A. Smith wrote this. B.\n",
    )
  }

  // A line break between two lines of a paragraph or of a list item is a space
  // for LanguageTool. With the line break, LanguageTool Premium reported
  // `\nprogramme` with the suggestion "programme program". A line break before a
  // blank line, a headline, a new list item, a keyword line or a table, and every
  // line break in a verse block, stays a line break.
  @Test
  fun testLineBreaksInParagraphs() {
    assertPlainText(
      "The university runs a summer\nprogramme for students.\n",
      "The university runs a summer programme for students.\n",
    )
    assertPlainText(
      "First line\n  indented second line.\n\nNew paragraph.\n",
      "First line indented second line.\n\nNew paragraph.\n",
    )
    assertPlainText(
      "- Test\n- Alpha\n\nText.\n",
      "\nTest\n\n\nAlpha\n\n\nText.\n",
    )
    assertPlainText(
      "- First item\n  continues.\n  - Nested item\n- Second item\n",
      "\nFirst item continues.\n\n\nNested item\n\n\nSecond item\n\n",
    )
    assertPlainText(
      "Some text\n* Headline\nMore text\n#+TITLE: Title\nEven more\n| a | b |\n",
      "Some text\n\nHeadline\n\nMore text\n\nTitle\n\nEven more\n\na\n\nb\n\n\n\n",
    )
    assertPlainText(
      "#+BEGIN_VERSE\nRoses are red,\nviolets are blue.\n#+END_VERSE\n",
      "\nRoses are red,\nviolets are blue.\n\n",
    )
  }

  @Test
  fun testDescriptionListTerm() {
    // The term in "- Term :: body" must reach LanguageTool as text so that
    // typos in the term get caught.
    assertPlainText(
      "- Apple :: a red fruit\n",
      "\nApple\na red fruit\n\n",
    )
    assertPlainText(
      "- [X] Mitochondria :: the powerhouse of the cell\n",
      "\nMitochondria\nthe powerhouse of the cell\n\n",
    )
    // Bullet without a description term still works.
    assertPlainText(
      "- a plain bullet\n",
      "\na plain bullet\n\n",
    )
    // The same fix must apply to every other bullet type org accepts:
    // "+", indented "*", numbered, and alphabetical bullets.
    assertPlainText(
      "+ Apple :: a red fruit\n",
      "\nApple\na red fruit\n\n",
    )
    assertPlainText(
      "  * Apple :: a red fruit\n",
      "\nApple\na red fruit\n\n",
    )
    assertPlainText(
      "1. Apple :: a red fruit\n",
      "\nApple\na red fruit\n\n",
    )
  }

  @Test
  fun testWrappedListItems() {
    // Continuation lines indented to the bullet's body column belong to the
    // same item — they must not be split into a new paragraph, otherwise
    // LanguageTool flags the wrapped sentence as not starting with uppercase.
    assertPlainText(
      """
      + A long sentence that wraps. A long sentence
        that wraps.

      """.trimIndent(),
      "\nA long sentence that wraps. A long sentence that wraps.\n\n",
    )
    assertPlainText(
      """
      + first
        continuation
      + second

      """.trimIndent(),
      "\nfirst continuation\n\n\nsecond\n\n",
    )
    assertPlainText(
      """
      + first
        continuation

      after

      """.trimIndent(),
      "\nfirst continuation\n\n\nafter\n",
    )
    // Same wrap behaviour must hold for every bullet type org accepts.
    // "-" (1-char body, continuation indent 2):
    assertPlainText(
      """
      - first
        continuation

      """.trimIndent(),
      "\nfirst continuation\n\n",
    )
    // Indented "*" (1-char body, continuation indent 4 because the bullet
    // itself is indented at column 2). Cannot use trimIndent here because it
    // would strip the leading whitespace and turn "  * first" into "* first",
    // which the parser would correctly classify as a headline rather than an
    // (indented) list item.
    assertPlainText(
      "  * first\n    continuation\n",
      "\nfirst continuation\n\n",
    )
    // Numbered bullet "1." (2-char body, continuation indent 3):
    assertPlainText(
      """
      1. first
         continuation

      """.trimIndent(),
      "\nfirst continuation\n\n",
    )
  }

  @Test
  fun testTables() {
    assertPlainText(
      """
      This is a test.
      | Test1 | Test2 | Test3 |
      |-------+-------+-------|
      | Test4 | Test5 | Test6 |
      | Test7 | Test8 | Test9 |
      This is another test.

      """.trimIndent(),
      """
      This is a test.

      Test1

      Test2

      Test3







      Test4

      Test5

      Test6




      Test7

      Test8

      Test9



      This is another test.

      """.trimIndent(),
    )
  }

  @Test
  fun testBabelCalls() {
    assertPlainText(
      """
      This is a test.
      #+CALL: Contents.
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testClocks() {
    assertPlainText(
      """
      This is a test.
      CLOCK: [1234-05-06 07:08]
      CLOCK: [1234-05-06 07:08-09:10] => 1:23
      CLOCK: [1234-05-06 07:08]--[1234-05-06 07:08] => 1:23
      This is another test.

      """.trimIndent(),
      "This is a test.\n\n\n\nThis is another test.\n",
    )
  }

  @Test
  fun testDiarySexps() {
    assertPlainText(
      """
      This is a test.
      %%(Contents.
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testPlannings() {
    assertPlainText(
      """
      * Test
      DEADLINE: [1234-05-06 Sat 07:08]
      This is a test.

      """.trimIndent(),
      "\nTest\n\n\nThis is a test.\n",
    )
  }

  @Test
  fun testComments() {
    assertPlainText(
      """
      This is a test.
        #	Comment
      # Another comment
      This is another test.

      """.trimIndent(),
      "This is a test.\nThis is another test.\n",
    )
  }

  @Test
  fun testFixedWidthLines() {
    assertPlainText(
      """
      This is a test.
        :
      : Contents.
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nContents.\nThis is another test.\n",
    )
  }

  @Test
  fun testHorizontalRules() {
    assertPlainText(
      """
      This is a test.
      -----
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testProseKeywords() {
    assertPlainText(
      """
      #+TITLE: A Short Title
      #+subtitle: A *bold* subtitle
      This is a test.

      """.trimIndent(),
      "\nA Short Title\n\n\nA bold subtitle\n\nThis is a test.\n",
    )
    assertPlainText(
      "#+DESCRIPTION: A short description\nThis is a test.\n",
      "\nA short description\n\nThis is a test.\n",
    )
    assertPlainText(
      "#+TITLE:\nThis is a test.\n",
      "\n\n\nThis is a test.\n",
    )
  }

  @Test
  fun testKeywords() {
    assertPlainText(
      """
      This is a test.
      #+TAGS: test1 test2
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testLatexEnvironments() {
    assertPlainText(
      """
      This is a test.
      \begin{test}
        Contents 1.
        \begin{equation}
          Contents 2.
        \end{equation}
        Contents 3.
      \end{test}
      This is another test.

      """.trimIndent(),
      "This is a test.\n\nThis is another test.\n",
    )
  }

  @Test
  fun testEntities() {
    assertPlainText(
      "This is a test: \\entityone, \\entitytwo{}.\n",
      "This is a test: Dummy0, Dummy1.\n",
    )
  }

  // The text in `\text{...}` of a LaTeX fragment or environment is a label.
  @Test
  fun testLatexTextIsLabel() {
    val code =
      "The speed \$v_\\text{max}\$ and \\(w_\\text{min}\\) are high.\n\n" +
        "\\begin{equation}\nf = 1 \\quad \\text{for all}\n\\end{equation}\n"
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("org")
    builder.setSettings(Settings())
    assertEquals(
      "The speed Dummy0 and Dummy1 are high.\n\n\n",
      builder.addCode(code).build().plainText,
    )
    assertEquals(
      listOf("max", "min", "for all"),
      builder.labels.map { code.substring(it.fromPos, it.toPos) },
    )
  }

  // The text of an inline footnote is a label checked as prose; the footnote
  // does not split the sentence. A formula in it is a placeholder in the label,
  // and its own label follows. A footnote may be wrapped over several lines; one
  // with no `]` before the blank line that ends its paragraph is sent as typed.
  @Test
  fun testInlineFootnoteIsProseLabel() {
    val code =
      "The lens[fn:: With a short focal length \\(f_\\text{ob}\\).] is thin, " +
        "the mirror[fn:note: See [[https://example.org][the page]].] is not.\n" +
        "A wrapped[fn:: footnote\nover two lines.] ends here.\n\n" +
        "An open[fn:: footnote\n\nends here.\n"
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("org")
    builder.setSettings(Settings())
    assertEquals(
      "The lens is thin, the mirror is not. A wrapped ends here.\n\n" +
        "An open[fn:: footnote\n\nends here.\n",
      builder.addCode(code).build().plainText,
    )
    assertEquals(
      listOf(
        "With a short focal length Dummy0.",
        "ob",
        "See the page.",
        "footnote over two lines.",
      ),
      builder.labels.map { it.annotatedText.plainText },
    )
    assertEquals(
      listOf(
        "With a short focal length \\(f_\\text{ob}\\).",
        "ob",
        "See [[https://example.org][the page]].",
        "footnote\nover two lines.",
      ),
      builder.labels.map { code.substring(it.fromPos, it.toPos) },
    )
    assertEquals(listOf(true, false, true, true), builder.labels.map { it.isProse })
  }

  // A word with a subscript or superscript in braces is one placeholder, and the
  // text in the braces is a label. Text with no letter adds no label. Without
  // braces, the text stays as typed.
  @Test
  fun testBracedScriptsAreLabels() {
    val code = "Water is H_{2}O, x^{high} and x_{a}^{b}, not v_max.\n"
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("org")
    builder.setSettings(Settings())
    assertEquals(
      "Water is Dummy0, Dummy1 and Dummy2, not v_max.\n",
      builder.addCode(code).build().plainText,
    )
    assertEquals(
      listOf("high", "a", "b"),
      builder.labels.map { code.substring(it.fromPos, it.toPos) },
    )
  }

  @Test
  fun testLatexFragments() {
    assertPlainText(
      "This is a test: \\test[abc][def]{ghi}.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: \\(E = mc^2\\).\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: \\[E = mc^2\\].\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: $\$E = mc^2$$.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: \$E$.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: \$E = mc^2$.\n",
      "This is a test: Dummy0.\n",
    )
  }

  // Math between dollars follows Org's rule; the expected results are those of
  // org-element-parse-buffer in Org 10.
  @Test
  fun testDollarLatexFragmentsFollowOrgsRule() {
    assertPlainText("Price \$a b\$ end.\n", "Price Dummy0 end.\n")
    assertPlainText("From \$20 to \$30, see \$x = 1\$.\n", "From \$20 to \$30, see Dummy0.\n")
    assertPlainText("Text \$\$ a \$\$ end.\n", "Text Dummy0 end.\n")
    assertPlainText("Dash \$a\$—then.\n", "Dash Dummy0—then.\n")

    // Org's parser allows any number of line breaks, although its manual says
    // two, and a list item continues on its indented lines.
    assertMath("Three breaks \$a\nb\nc\nd\$ end.\n")
    assertMath("- item \$a\n  more b\$ end.\n")
    assertMath("Text \$a\r\nb\$ end.\r\n")

    // No math: whitespace or "," after the opening "$", whitespace or "," before
    // the closing one, a letter after the closing one, and dollars that nothing
    // closes.
    assertNoMath("Space \$ a\$ end.\n", "\$ a\$")
    assertNoMath("Comma \$a,\$ end.\n", "\$a,\$")
    assertNoMath("Letter after \$a\$x.\n", "\$a\$x")
    assertNoMath("Costs \$\$ and more.\n", "\$\$ and")
    assertNoMath("SO\$^2- here, never closed. This is a sentence.\n", "SO\$^2- here")
  }

  // With ltex.dollarMath false for Org, dollars are ordinary text, and the other
  // kinds of math stay math.
  @Test
  fun testDollarMathOff() {
    val orgOff = Settings(_dollarMath = mapOf("org" to false))
    assertPlainText(
      "Price \$a b\$, \$\$ c \$\$ and \\(d\\) here.\n",
      "Price \$a b\$, \$\$ c \$\$ and Dummy0 here.\n",
      orgOff,
    )
    assertPlainText(
      "Price \$a b\$, \$\$ c \$\$ and \\(d\\) here.\n",
      "Price Dummy0, Dummy1 and Dummy2 here.\n",
      Settings(_dollarMath = mapOf("markdown" to false)),
    )
  }

  // The closing dollars must be in the element of the opening ones.
  @Test
  fun testDollarLatexFragmentsEndWithTheirElement() {
    assertNoMath("Text \$a\n\nb\$ end.\n", "\$a")
    assertNoMath("Text \$a\n   \nb\$ end.\n", "\$a")
    assertNoMath("Text \$a\n* Heading\nb\$ end.\n", "\$a")
    assertNoMath("Text \$a\n- item\nb\$ end.\n", "\$a")
    assertNoMath("- item \$a\n- other b\$ end.\n", "\$a")
    assertNoMath("Text \$a\n| t | b\$ |\n", "\$a")
    assertNoMath("Text \$a\n: fixed b\$ x\n", "\$a")
    assertNoMath("Text \$a\n#+begin_quote\nb\$ end.\n#+end_quote\n", "\$a")
    assertNoMath("Text \$\$a\n\nb\$\$ end.\n", "\$\$a")
  }

  // A "$" that nothing closes, followed by a long document, used to overflow the
  // stack of the thread that checks, as the pattern for inline math recursed once
  // per character. The thread here has a stack of 512 KiB, half the default.
  @Test
  fun testUnclosedDollarBeforeLongDocument() {
    val code: String =
      "SO\$^2- here.\n" + "This sentence is prose.\n".repeat(4000) + "\nThe last paragraph.\n"
    var plainText = ""
    val thread =
      Thread(
        null,
        { plainText = buildAnnotatedText(code).plainText },
        "check",
        STACK_SIZE,
      )
    thread.start()
    thread.join()
    assertTrue(plainText.startsWith("SO\$^2- here."))
    assertTrue(plainText.endsWith("The last paragraph.\n"))
  }

  @Test
  fun testExportSnippets() {
    assertPlainText(
      "This is a test: @@html:<b>@@Test@@html:</b>@@.\n",
      "This is a test: Test.\n",
    )
  }

  @Test
  fun testFootnoteReferences() {
    assertPlainText(
      "This is a test[fn:1].\n",
      "This is a test.\n",
    )
    assertPlainText(
      "This is a test[fn:1:contents].\n",
      "This is a test.\n",
    )
    assertPlainText(
      "This is a test[fn::contents].\n",
      "This is a test.\n",
    )
  }

  @Test
  fun testInlineBabelCalls() {
    assertPlainText(
      "This is a test: call_test(abc, def).\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: call_test[foo](abc, def)[bar].\n",
      "This is a test: Dummy0.\n",
    )
  }

  @Test
  fun testInlineSourceBlocks() {
    assertPlainText(
      "This is a test: src_abc{def}.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: src_abc[foo]{def}.\n",
      "This is a test: Dummy0.\n",
    )
  }

  @Test
  fun testLinks() {
    assertPlainText(
      "This is a test: <<<test>>>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <<test>>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <https://bsplines.org/>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: https://bsplines.org/.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: [[https://bsplines.org/]].\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: [[https://bsplines.org/][a *good* test]].\n",
      "This is a test: a good test.\n",
    )
  }

  @Test
  fun testMacros() {
    assertPlainText(
      "This is a test: {{{test(abc, def)}}}.\n",
      "This is a test: Dummy0.\n",
    )
  }

  @Test
  fun testStatisticsCookies() {
    assertPlainText(
      "This is a test: [50%], [1/3].\n",
      "This is a test: Dummy0, Dummy1.\n",
    )
  }

  @Test
  fun testTimestamps() {
    assertPlainText(
      "This is a test: <%%(abv)>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <1234-05-06 Sat 07:08>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <1234-05-06 Sat 07:08 +1w>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <1234-05-06 Sat 07:08 -2d>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <1234-05-06 Sat 07:08 +1w -2d>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: [1234-05-06 Sat 07:08].\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <1234-05-06 Sat 07:08>--<1234-05-06 Sat 07:08>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: <1234-05-06 Sat 07:08-09:10>.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: [1234-05-06 Sat 07:08]--[1234-05-06 Sat 07:08].\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: [1234-05-06 Sat 07:08-09:10].\n",
      "This is a test: Dummy0.\n",
    )
  }

  @Test
  fun testTextMarkup() {
    assertPlainText(
      "This is a test: *Test*.\n",
      "This is a test: Test.\n",
    )
    assertPlainText(
      "This is a test: +Test+.\n",
      "This is a test: Test.\n",
    )
    assertPlainText(
      "This is a test: /Test/.\n",
      "This is a test: Test.\n",
    )
    assertPlainText(
      "This is a test: =Test=.\n",
      "This is a test: Dummy0.\n",
    )
    assertPlainText(
      "This is a test: _Test_.\n",
      "This is a test: Test.\n",
    )
    assertPlainText(
      "This is a test: ~Test~.\n",
      "This is a test: Dummy0.\n",
    )
  }

  private companion object {
    const val STACK_SIZE: Long = 512L * 1024L
  }

  private fun assertMath(code: String) {
    assertTrue(buildAnnotatedText(code).plainText.contains("Dummy0"), code)
  }

  // The opening dollar and the text after it stay in the plain text.
  private fun assertNoMath(
    code: String,
    expectedText: String,
  ) {
    val plainText: String = buildAnnotatedText(code).plainText
    assertTrue(plainText.contains(expectedText), "'$expectedText' not in '$plainText'")
  }
}
