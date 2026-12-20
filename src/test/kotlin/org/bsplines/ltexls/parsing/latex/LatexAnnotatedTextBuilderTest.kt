/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing.latex

import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilder
import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilderTest
import org.bsplines.ltexls.settings.Settings
import org.languagetool.markup.AnnotatedText
import org.languagetool.markup.TextPart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Suppress("LargeClass")
class LatexAnnotatedTextBuilderTest : CodeAnnotatedTextBuilderTest("latex") {
  @Test
  @Suppress("LongMethod")
  fun testTextMode() {
    assertPlainText(
      """
      We can do
      \begin{itemize}[first-{test}]{[second]-test}
        \item this or
        \item that.
      \end{itemize}

      """.trimIndent(),
      "We can do this or that. ",
    )
    assertPlainText(
      """
      This is a test.
      \begin{frame}{Test 1}{Test 2}
        Frame 1.
      \end{frame}
      \begin{frame}[noframenumbering]{Test 3}{Test 4}
        Frame 2.
      \end{frame}
      Final sentence.

      """.trimIndent(),
      "This is a test. Test 1 Test 2 Frame 1. Test 3 Test 4 Frame 2. Final sentence. ",
    )
    assertPlainText("This is good\\dots No, it isn't.\n", "This is good\u2026 No, it isn't. ")
    assertPlainText("This is a test of\\\\line breaks.\n", "This is a test of line breaks. ")
    assertPlainText(
      """
      This is a sentence.%

      This is another sentence.

      """.trimIndent(),
      "This is a sentence.\n\nThis is another sentence. ",
    )
    assertPlainText(
      """
      This is a sentence.%

      This is another sentence.

      """.trimIndent(),
      "This is a sentence.\n\nThis is another sentence. ",
    )
    assertPlainText("This is a \\textcolor{mittelblau}{test}.\n", "This is a test. ")
    assertPlainText("This is a \\raisebox{-0.5\\height-0.5mm}{test}.\n", "This is a test. ")
    assertPlainText("This is a &test.\n", "This is a test. ")
    assertPlainText(
      "You can see this in \\hyperref[alg:abc]{Sec.\\ \\ref*{alg:abc}}.\n",
      "You can see this in Sec. Dummy0. ",
    )
    assertPlainText(
      "This is a te\\-st. Another te\"-st. Donau\"=Dampf\"\"schiff\"~Fahrt.\n",
      "This is a test. Another test. Donau-Dampfschiff-Fahrt. ",
    )
    assertPlainText(
      "Ich hei\\ss{}e anders. Das Wasser ist hei\\ss.\n",
      "Ich hei\u00dfe anders. Das Wasser ist hei\u00df. ",
    )
    assertPlainText(
      "Das macht dann 10 \\euro. Oder z.\\,B. vielleicht doch 12~\\euro{}?\n",
      "Das macht dann 10 \u20ac. Oder z.\u202fB. vielleicht doch 12\u00a0\u20ac? ",
    )
    assertPlainText(
      """
      \"E\"in T\"ext m\"{i}t v\"i\"{e}l\"en \"{U}ml\"a\"{u}t\"en.

      """.trimIndent(),
      "\u00cb\u00efn T\u00ebxt m\u00eft v\u00ef\u00ebl\u00ebn \u00dcml\u00e4\u00fct\u00ebn. ",
    )
    assertPlainText(
      "\\AA\\L\\O\\SS",
      "\u00c5\u0141\u00d8\u1e9e",
    )
    assertPlainText(
      "\\aa\\i\\j\\l\\o\\ss",
      "\u00e5\u0131\u0237\u0142\u00f8\u00df",
    )
    assertPlainText(
      "\\`A\\'A\\^A\\~A\\\"A\\=A\\.A" +
        "\\H{O}\\b{B}\\c{C}\\d{A}\\k{A}\\r{A}\\u{A}\\v{C}",
      "\u00c0\u00c1\u00c2\u00c3\u00c4\u0100\u0226" +
        "\u0150\u1e06\u00c7\u1ea0\u0104\u00c5\u0102\u010c",
    )
    assertPlainText(
      "\\`a\\'a\\^a\\~a\\\"a\\=a\\.a" +
        "\\H{o}\\b{b}\\c{c}\\d{a}\\k{a}\\r{a}\\u{a}\\v{c}",
      "\u00e0\u00e1\u00e2\u00e3\u00e4\u0101\u0227" +
        "\u0151\u1e07\u00e7\u1ea1\u0105\u00e5\u0103\u010d",
    )
    assertPlainText(
      "Nih\\'o\u014b\\=go \\u{y} {\\v Z}{\\'a}k",
      "Nih\u00f3\u014b\u1e21o y\u0306 \u017d\u00e1k",
    )
    assertPlainText(
      "This is a test: a, b, \\dots, c.\n",
      "This is a test: a, b, \u2026, c. ",
    )
    assertPlainText(
      "This is a test -- this is another test --- this is the final test.\n",
      "This is a test \u2013 this is another test \u2014 this is the final test. ",
    )
    assertPlainText(
      "This ``is'' a \"`test.\"'\n",
      "This \u201cis\u201d a \u201etest.\u201c ",
    )
    assertPlainText(
      """
      \section{Heading}
      This is a test.
      \subsection[abc]{This is another heading.}
      This is another test.

      """.trimIndent(),
      "Heading. This is a test. This is another heading. This is another test. ",
    )
    assertPlainText(
      """
      \titleformat{\chapter}{\huge\normalfont\bfseries}{\thechapter}{1em}{}
      \section{Heading}
      Test text.

      """.trimIndent(),
      " Heading. Test text. ",
    )
    assertPlainText(
      """
      This is a test: \cite{test1}, \cite[a]{test2}, \cite[a][b]{test3}.
      \textcites{test1}{test2}{test3} shows that this should be plural.
      \textcites(a)(b)[c][]{test1}[][d]{test2}[e][f]{test3} proves another error.

      """.trimIndent(),
      "This is a test: [0], [1], [2]. " +
        "Dummies shows that this should be plural. " +
        "Dummies proves another error. ",
    )
    assertPlainText(
      "\\cites{test}",
      "[0, 1]",
    )
    assertPlainText(
      "Designed~\\cites{a}{b} and~\\cite{c}, see Ref.~\\autocite{d} by \\citeauthor{e}.\n",
      "Designed\u00a0[0, 1] and\u00a0[2], see Ref.\u00a0[3] by Dummy4. ",
    )
    assertPlainText(
      "Entworfen~\\cite{a}, aber nicht getestet.\n",
      "Entworfen\u00a0[0], aber nicht getestet. ",
      Settings(
        _languageShortCode = "de-DE",
        _languageToolHttpServerUri = "https://api.languagetoolplus.com",
        _languageToolOrgUsername = "user",
        _languageToolOrgApiKey = "key",
      ),
    )
    assertPlainText(
      "\\textcites{test}",
      "Dummies",
    )
    assertPlainText(
      "\\textcites{test}",
      "Dummys",
      Settings(_languageShortCode = "de-DE"),
    )
    assertPlainText(
      "\\textcites{test}",
      "Dumma-0",
      Settings(_languageShortCode = "sv"),
    )
    assertPlainText(
      "\\textcites{test}",
      "Maniquíes-0",
      Settings(_languageShortCode = "es-AR"),
    )
    assertPlainText(
      "\\textcites{test}",
      "Dummy's+0",
      Settings(_languageShortCode = "nl"),
    )
    assertPlainText(
      """
      This is a test, \egc an actual test \eg{} test.
      This is a test, \iec an actual test \ie{} test.

      """.trimIndent(),
      "This is a test, e.g., an actual test e.g. test. " +
        "This is a test, i.e., an actual test i.e. test. ",
    )
    assertPlainText(
      """
      This is a test.
      \begin{textblock*}{1mm}[2mm,3mm](4mm,5mm)
        abc\end{textblock*}
      This is another test.

      """.trimIndent(),
      "This is a test. abc This is another test. ",
    )
    assertPlainText(
      "\\setcounter{a}[b]{c} This is an test.\n",
      "a[b]c This is an test. ",
    )
    assertPlainText(
      "This is a test: \\colorbox{abc}{def}.\n",
      "This is a test: def. ",
    )
    assertPlainText(
      "This is a test: \\colorbox{abc}{def}.\n",
      "This is a test: Dummy0def. ",
      Settings(_latexCommands = mapOf(Pair("\\colorbox{}", "dummy"))),
    )
    assertPlainText(
      "This is a test: \\foobar{abc}{def}.\n",
      "This is a test: abc def. ",
    )
    assertPlainText(
      "This is a test: \\foobar{abc}{def}.\n",
      "This is a test: abc def. ",
      Settings(_latexCommands = mapOf(Pair("\\foobar{}{}", "default"))),
    )
    assertPlainText(
      "This is a test: \\foobar{abc}{def}.\n",
      "This is a test: . ",
      Settings(_latexCommands = mapOf(Pair("\\foobar{}{}", "ignore"))),
    )
    assertPlainText(
      "This is a test: \\foobar{abc}{def}.\n",
      "This is a test: Dummy0. ",
      Settings(_latexCommands = mapOf(Pair("\\foobar{}{}", "dummy"))),
    )
    assertPlainText(
      "This is a test: \\foobar{abc}{def}.\n",
      "This is a test: Dummies. ",
      Settings(_latexCommands = mapOf(Pair("\\foobar{}{}", "pluralDummy"))),
    )
    assertPlainText(
      "This is a test: \\foobar{abc}{def}.\n",
      "This is a test: Ina0. ",
      Settings(_latexCommands = mapOf(Pair("\\foobar{}{}", "vowelDummy"))),
    )
    assertPlainText(
      "This is a test: \\begin{foobar}{abc}def\\end{foobar}.\n",
      "This is a test: def. ",
    )
    assertPlainText(
      "This is a test: \\begin{foobar}{abc}def\\end{foobar}.\n",
      "This is a test: def. ",
      Settings(_latexEnvironments = mapOf(Pair("foobar", "default"))),
    )
    assertPlainText(
      "This is a test: \\begin{foobar}{abc}def\\end{foobar}.\n",
      "This is a test: abcdef. ",
      Settings(_latexEnvironments = mapOf(Pair("\\begin{foobar}", "default"))),
    )
    assertPlainText(
      "This is a test: \\begin{foobar}{abc}def\\end{foobar}.\n",
      "This is a test: def. ",
      Settings(_latexEnvironments = mapOf(Pair("\\begin{foobar}{}", "default"))),
    )
    assertPlainText(
      "This is a test: \\begin{foobar}{abc}def\\end{foobar}.\n",
      "This is a test: . ",
      Settings(_latexEnvironments = mapOf(Pair("foobar", "ignore"))),
    )

    run {
      val annotatedText = buildAnnotatedText("\\cite{Kubota}*{Theorem 3.7}\n")
      val start = annotatedText.getOriginalTextPositionFor(5, false)
      val end = annotatedText.getOriginalTextPositionFor(8, true)
      assertTrue(start < end, "$start not smaller than $end")
    }

    run {
      val annotatedText = buildAnnotatedText("\\v{S}ekki\n")
      assertEquals(0, annotatedText.getOriginalTextPositionFor(0, false))
      assertEquals(5, annotatedText.getOriginalTextPositionFor(1, false))
      assertEquals(6, annotatedText.getOriginalTextPositionFor(2, false))
      assertEquals(7, annotatedText.getOriginalTextPositionFor(3, false))
      assertEquals(8, annotatedText.getOriginalTextPositionFor(4, false))
    }
  }

  @Test
  fun testTikzMode() {
    assertPlainText("This is a \\tikzset{bla}test.\n", "This is a test. ")
    assertPlainText(
      """
      This is a test.
      \begin{tikzpicture}
        \node[color=mittelblau] at (42mm,0mm) {qwerty};
      \end{tikzpicture}
      This is another sentence.

      """.trimIndent(),
      "This is a test. This is another sentence. ",
    )
    assertPlainText(
      """
      This is a test:
      \begin{tikzpicture}
        \node {$\dots$};
        \node {${"$"}a$};
      \end{tikzpicture}

      """.trimIndent(),
      "This is a test: ",
    )
  }

  // A siunitx quantity, number or unit is one placeholder, and a list of them
  // a plural placeholder: siunitx prints the number in the document's format,
  // so the number as typed is not checked.
  @Test
  fun testSiunitx() {
    assertPlainText(
      "Ein Spieler von \\SI{1.8}{\\meter} steht \\qty[mode=text]{50}{\\metre} entfernt.\n",
      "Ein Spieler von Dummy0 steht Dummy1 entfernt. ",
    )
    assertPlainText(
      "Pixel von einigen \\si{\\micro\\meter}, also \\num{3.14} oder \\unit{\\kg}.\n",
      "Pixel von einigen Dummy0, also Dummy1 oder Dummy2. ",
    )
    assertPlainText(
      "Lengths from \\SIrange{1}{2}{\\meter} and \\qtyrange[mode=text]{1}{2}{\\meter}, " +
        "values \\numrange{1}{2}, \\numproduct{1 x 2} and \\qtyproduct{1 x 2}{\\meter}.\n",
      "Lengths from Dummy0 and Dummy1, values Dummy2, Dummy3 and Dummy4. ",
    )
    assertPlainText(
      "The \\numlist{1;2;3}, \\qtylist{1;2}{\\meter} and \\SIlist[mode=text]{1;2}{\\meter} are lists.\n",
      "The Dummies, Dummies and Dummies are lists. ",
    )
    assertPlainText(
      "An angle of \\ang{30}, \\complexnum{1+2i} or \\complexqty{1+2i}{\\ohm} in \\tablenum{3.14}.\n",
      "An angle of Dummy0, Dummy1 or Dummy2 in Dummy3. ",
    )
  }

  // Text in a formula is a label, checked after the text, and the formula is
  // one placeholder.
  @Test
  fun testTextInMathIsLabel() {
    val code = "Es gilt \$\\theta_\\text{mittags} = 18^\\circ\$, wobei \$\\text{f\\\"ur \$x\$}\$.\n"
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("latex")
    builder.setSettings(Settings(_languageShortCode = "de-DE"))
    val annotatedText: AnnotatedText = builder.addCode(code).build()
    assertEquals("Es gilt Dummy0, wobei Dummy2. ", annotatedText.plainText)

    val labels: List<AnnotatedTextFragment.Label> = builder.labels
    assertEquals(
      listOf("mittags", "f\\\"ur \$x\$"),
      labels.map { code.substring(it.fromPos, it.toPos) },
    )
    assertEquals(listOf("mittags", "für Ina1"), labels.map { it.annotatedText.plainText })

    // A command replaced by a placeholder in text, such as `\meter`, adds none in math.
    assertPlainText(
      "Es gilt \$f = \\SI{0.25}{\\meter} - \\SI{1.25}{\\meter}\$ hier.\n",
      "Es gilt Ina0 hier. ",
    )

    // The space `\,` before a unit does not follow the placeholder.
    assertPlainText("Das sind etwa \$14\\,\\text{dpt}\$. Mit\n", "Das sind etwa Dummy0. Mit ")

    // A tcolorbox with an `ams equation` option is a displayed equation.
    assertPlainText(
      "Es gilt\n\\begin{tcolorbox}[ams equation, BoxedEquation]\n" +
        "V = \\frac{s_0}{f}\\,\\text{.}\n\\end{tcolorbox}\nMan kann.\n",
      "Es gilt Dummy0. Man kann. ",
    )
    assertPlainText(
      "Eine \\begin{tcolorbox}[colback=red]\nBox.\n\\end{tcolorbox}\n",
      "Eine Box. ",
    )

    // Punctuation alone in `\text` ends the sentence after the placeholder.
    assertPlainText(
      "Es gilt\n\\begin{equation}\n  B = f\\,\\alpha\\text{.}\n\\end{equation}\nDann.\n",
      "Es gilt Dummy0. Dann. ",
    )
    assertPlainText(
      "Es gilt\n\\begin{equation}\n  B = f\\text{.}\n  \\label{eq:b}\n\\end{equation}\nDann.\n",
      "Es gilt Dummy0. Dann. ",
    )
  }

  @Test
  @Suppress("LongMethod")
  fun testMathMode() {
    assertPlainText(
      """
      Recall that
      \begin{equation*}
        \begin{cases}
          a&\text{if ${"$"}b$,}\\
          c&\text{otherwise.}
        \end{cases}
      \end{equation*}
      Now we argue.

      """.trimIndent(),
      "Recall that Dummy1 Now we argue. ",
    )
    assertPlainText("This equals \$a^{b}$.\n", "This equals Ina0. ")
    assertPlainText(
      """
      This is the proof:
      \begin{equation}
          a^2 + b^2 = c^2\hspace*{10mm}.\quad\qed
      \end{equation}

      """.trimIndent(),
      "This is the proof: Dummy0. ",
    )
    assertPlainText(
      """
      This is another proof:
      \begin{equation}
          a^2 + b^2 = c^2.\\[-6.4em]\qquad\notag
      \end{equation}

      """.trimIndent(),
      "This is another proof: Dummy0. ",
    )
    assertPlainText(
      """
      This equals
      \begin{equation}
        \begin{split}
          abcdef.
        \end{split}
      \end{equation}
      This is the next sentence.

      """.trimIndent(),
      "This equals Dummy0. This is the next sentence. ",
    )
    assertPlainText(
      """
      This is an equation:
      \begin{equation}
          a^2 + b^2 = c^2,\qquad\text{which proves the theorem.}\end{equation}%
      This is a sentence.

      """.trimIndent(),
      "This is an equation: Dummy0, This is a sentence. ",
    )
    assertPlainText(
      """
      This is a test:
      \begin{equation*}
        a \text{,~and} b.
      \end{equation*}

      """.trimIndent(),
      "This is a test: Dummy0. ",
    )
    assertPlainText(
      """
      This is a test:
      \begin{equation}
          Gau\ss{}: \O(n^2).
      \end{equation}
      This is another test: ${"$"}Gau\ss{}: \O(n^2)$.

      """.trimIndent(),
      "This is a test: Dummy0. This is another test: Dummy1. ",
    )
    assertPlainText(
      """
      This is a test:
      \[
        E = mc^2.
      \]
      And this is another one: \(c^2\).

      """.trimIndent(),
      "This is a test: Dummy0. And this is another one: Dummy1. ",
    )
    assertPlainText(
      """
      This is a test: ${"$"}a = b \footnote{This is another test: ${"$"}c$.}$.
      This is the next sentence: ${"$"}E = mc^2$.

      """.trimIndent(),
      "This is a test: Ina0. This is the next sentence: Ina1. ",
    )
    assertPlainText(
      """
      This is a test: ${"$"}a, b, \dots, c$.
      Second sentence: a, b, $\dots$, c.

      """.trimIndent(),
      "This is a test: Ina0. Second sentence: a, b, Dummy1, c. ",
    )
    assertPlainText(
      "Das ist ein Test: \$E = mc^2$, ${"$"}f$ und ${"$"}b$.\n",
      "Das ist ein Test: Ina0, Ina1 und Dummy2. ",
      Settings(_languageShortCode = "de-DE"),
    )
    assertPlainText(
      "Das ist ein Test: \$E = mc^2$, ${"$"}f$ und ${"$"}b$.\n",
      "Das ist ein Test: KiloTango0, KiloTango1 und KiloTango2. ",
      Settings(
        _languageShortCode = "de-DE",
        _languageToolHttpServerUri = "https://api.languagetoolplus.com",
        _languageToolOrgUsername = "user",
        _languageToolOrgApiKey = "key",
      ),
    )
    assertPlainText(
      "C'est un test: \$E = mc^2$.\n",
      "C'est un test: Jimmy-0. ",
      Settings(_languageShortCode = "fr"),
    )
    assertPlainText(
      "Detta är ett test: \$E = mc^2$.\n",
      "Detta är ett test: Dummy-0. ",
      Settings(_languageShortCode = "sv"),
    )
    assertPlainText(
      "Esto es una prueba: \$E = mc^2$.\n",
      "Esto es una prueba: Maniquí-0. ",
      Settings(_languageShortCode = "es"),
    )
    assertPlainText(
      "Dit is een test: \$E = mc^2$.\n",
      "Dit is een test: Dummy+0. ",
      Settings(_languageShortCode = "nl"),
    )
    assertPlainText(
      "To jest test: \$E = mc^2$.\n",
      "To jest test: Atrapa-0. ",
      Settings(_languageShortCode = "pl"),
    )
    assertPlainText(
      """
      This is an ${"$"}A$, ${"$"}e$, ${"$"}F$, ${"$"}h$, ${"$"}I$, ${"$"}l$, ${"$"}M$,
      ${"$"}n$, ${"$"}O$, ${"$"}r$, ${"$"}S$, ${"$"}X$, $\ell$, $\mathcal{r}$.
      This is not a ${"$"}b$, ${"$"}C$, $\ella$, $\test a$, $\mathcal{b}$.

      """.trimIndent(),
      "This is an Ina0, Ina1, Ina2, Ina3, Ina4, Ina5, Ina6, " +
        "Ina7, Ina8, Ina9, Ina10, Ina11, Ina12, Ina13. " +
        "This is not a Dummy14, Dummy15, Dummy16, Dummy17, Dummy18. ",
    )

    assertOriginalTextPositions(
      """
      This is a test:
      \begin{equation}
        \scalebox{0.92}{${"$"}a$}.
      \end{equation}
      This is a sentence.

      """.trimIndent(),
      29,
      31,
    )
    assertOriginalTextPositions(
      """
      abc. Let ${"$"}$\footnote{${"$"}a$.}${"$"}$

      abc

      """.trimIndent(),
      16,
      18,
    )
    assertPlainTextPositions(
      """
      \begin{equation}
        X
      \end{equation}
      ${"$"}a$ ${"$"}b$ ${"$"}c$ ${"$"}d$ ${"$"}e$ ${"$"}f$ ${"$"}g$
      \ref{foo} \ref{bar} 5${"$"}\times$5

      """.trimIndent(),
      84,
      90,
      Settings(_languageShortCode = "fr"),
    )
  }

  @Test
  fun testRsweave() {
    assertPlainText(
      """
      \SweaveOpts{prefix.string=figures}
      This is a first sentence.

      <<import-packages, echo=false>>=
      library(tidyverse, quietly = T)
      @

      This is a second sentence.
      <<mca-graph, fig=true, echo=false>>=
      plot(1:1000, rnorm(1000))
      @

      """.trimIndent(),
      " This is a first sentence.\n\n\n\nThis is a second sentence. ",
      "rsweave",
    )
    assertPlainText(
      """
      <<import-packages>>=
      library(tidyverse)
      @

      """.trimIndent(),
      " ",
      "rsweave",
    )
    assertPlainText(
      """
      <<import-packages>>=
      library(tidyverse)
      @

      """.trimIndent(),
      "<<import-packages>>= library(tidyverse) @ ",
    )
  }

  @Test
  fun testContext() {
    assertPlainText(
      """
      This is a first sentence.

      \startformula
      E = mc^2
      \stopformula

      This is a second sentence.

      """.trimIndent(),
      "This is a first sentence.\n\nDummy0 \n\nThis is a second sentence. ",
      "context",
    )
  }

  @Test
  fun testMerging() {
    val annotatedText =
      buildAnnotatedText(
        """\hskip\textbf{SomeBoldText}% followed by a comment""",
      )
    val parts = annotatedText.getParts()
    assertEquals(5, parts.size)
    assertEquals(TextPart.Type.MARKUP, parts[0].type)
    assertEquals(TextPart.Type.FAKE_CONTENT, parts[1].type)
    assertEquals(TextPart.Type.TEXT, parts[2].type)
    assertEquals(TextPart.Type.MARKUP, parts[3].type)
    assertEquals(TextPart.Type.FAKE_CONTENT, parts[4].type)
  }

  @Test
  fun testSimpleWhitespace() {
    val annotatedText =
      buildAnnotatedText(
        "This is a test\nOver multiple\n\nLines.",
      )
    val parts = annotatedText.getParts()
    assertEquals(1, parts.size)
    assertEquals(TextPart.Type.TEXT, parts[0].type)
  }

  private fun assertOriginalTextPositions(
    code: String,
    plainTextStartPos: Int,
    plainTextEndPos: Int,
    settings: Settings = Settings(),
  ) {
    val annotatedText: AnnotatedText = buildAnnotatedText(code, settings)
    val originalTextStartPos: Int =
      annotatedText.getOriginalTextPositionFor(plainTextStartPos, false)
    val originalTextEndPos: Int =
      annotatedText.getOriginalTextPositionFor(plainTextEndPos, true)
    assertTrue(originalTextStartPos < originalTextEndPos)
  }

  @Test
  fun testDictionaryEntryJoining() {
    val settings =
      Settings(
        _allDictionaries =
          mapOf(Pair("en-US", setOf("Müller", "GreenTeam Penciltest"))),
      )

    // A single-word entry is left exactly as written, even when the source
    // splits it with an accent command: nothing needs joining, so LanguageTool
    // sees the user's own word.
    assertPlainText("Herr M\\\"uller kommt.\n", "Herr M\u00fcller kommt. ", settings)

    // A phrase wrapped over a source line break is contiguous in the plain text
    // (the newline collapses to a space), so it is joined into one token.
    assertPlainText("the GreenTeam\nPenciltest firm\n", "the GreenTeamPenciltest firm ", settings)

    // A tie (`~`) becomes a no-break space in the plain text; space separators
    // are normalized before matching, so the normal-space entry still matches,
    // and the tie is dropped by the join along with a plain space.
    assertPlainText(
      "the GreenTeam~Penciltest firm\n",
      "the GreenTeamPenciltest firm ",
      settings,
    )
  }

  private fun assertPlainTextPositions(
    code: String,
    originalTextStartPos: Int,
    originalTextEndPos: Int,
    settings: Settings = Settings(),
  ) {
    val annotatedText: AnnotatedText = buildAnnotatedText(code, settings)
    val plainStartPos: Int =
      AnnotatedTextFragment.getPlainTextPosition(annotatedText, originalTextStartPos, false)
    val plainEndPos: Int =
      AnnotatedTextFragment.getPlainTextPosition(annotatedText, originalTextEndPos, true)
    assertTrue(plainStartPos < plainEndPos)
  }
}
