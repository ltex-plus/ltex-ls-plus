/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilder
import org.bsplines.ltexls.parsing.CodeFragment
import org.bsplines.ltexls.parsing.org.OrgAnnotatedTextBuilder
import org.bsplines.ltexls.server.LtexLanguageServer
import org.bsplines.ltexls.server.LtexTextDocumentItem
import org.bsplines.ltexls.settings.Settings
import org.languagetool.markup.AnnotatedText
import org.languagetool.markup.AnnotatedTextBuilder
import org.languagetool.rules.RuleMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LanguageToolRuleMatchTest {
  @Test
  fun testIsCapitalizationRule() {
    for (ruleId: String in listOf(
      "QB_NEW_DE_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_LOWERCASE",
      "QB_NEW_DE_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_UPPERCASE",
      "QB_NEW_EN_CAPITALIZE_ERROR_IDS_6",
      "QB_NEW_EN_DECAPITALIZE_ERROR_IDS_6",
    )) {
      assertTrue(LanguageToolRuleMatch.isCapitalizationRule(ruleId), ruleId)
    }

    for (ruleId: String? in listOf(
      "QB_NEW_DE_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING",
      "QB_NEW_EN_ORTHOGRAPHY_ERROR_IDS_1",
      "MORFOLOGIK_RULE_EN_US",
      "UPPERCASE_SENTENCE_START",
      null,
    )) {
      assertFalse(LanguageToolRuleMatch.isCapitalizationRule(ruleId), ruleId.toString())
    }
  }

  @Test
  fun testIsUnknownWordRuleLegacyPrefixes() {
    // MORFOLOGIK_ / HUNSPELL_ prefixes — produced by LanguageTool's local Java
    // engine and anonymous HTTP tier across all Morfologik-backed languages.
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("MORFOLOGIK_RULE_EN_US"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("MORFOLOGIK_RULE_EN_GB"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("MORFOLOGIK_RULE_DE_DE"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("MORFOLOGIK_RULE_PT_BR"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("HUNSPELL_RULE"))
  }

  @Test
  fun testIsUnknownWordRuleLegacySuffixes() {
    // *_SPELLER_RULE / *_SPELLING_RULE — German, Swiss German, Austrian German,
    // French spelling rules.
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("GERMAN_SPELLER_RULE"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("AUSTRIAN_GERMAN_SPELLER_RULE"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("SWISS_GERMAN_SPELLER_RULE"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("FR_SPELLING_RULE"))
  }

  @Test
  fun testIsUnknownWordRuleSlovakSpecialCases() {
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("MUZSKY_ROD_NEZIV_A"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("ZENSKY_ROD_A"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("STREDNY_ROD_A"))
  }

  @Test
  fun testIsUnknownWordRulePremiumQbNewFamily() {
    // QB_NEW_*_ORTHOGRAPHY_* — Premium spell-check families empirically
    // observed via api.languagetoolplus.com for en-US, de-DE, es, fr, nl, pt-BR.
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("QB_NEW_EN_ORTHOGRAPHY_ERROR_IDS_1"))
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("QB_NEW_EN_ORTHOGRAPHY_ERROR_IDS_42"))
    assertTrue(
      LanguageToolRuleMatch.isUnknownWordRule(
        "QB_NEW_DE_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING",
      ),
    )
    assertTrue(
      LanguageToolRuleMatch.isUnknownWordRule(
        "QB_NEW_ES_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING",
      ),
    )
    assertTrue(
      LanguageToolRuleMatch.isUnknownWordRule(
        "QB_NEW_FR_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING",
      ),
    )
    assertTrue(
      LanguageToolRuleMatch.isUnknownWordRule(
        "QB_NEW_NL_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING",
      ),
    )
    assertTrue(
      LanguageToolRuleMatch.isUnknownWordRule(
        "QB_NEW_PT_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING",
      ),
    )
  }

  @Test
  fun testIsUnknownWordRulePremiumAiFamily() {
    // AI_*_GGEC_REPLACEMENT_ORTHOGRAPHY_* — Premium GGEC rules for de-AT and es-AR.
    // Note the trailing "_SPELL" vs "_SPELLING" variant — both caught via the
    // ORTHOGRAPHY substring.
    assertTrue(
      LanguageToolRuleMatch.isUnknownWordRule("AI_DE_GGEC_REPLACEMENT_ORTHOGRAPHY_SPELL"),
    )
    assertTrue(
      LanguageToolRuleMatch.isUnknownWordRule("AI_ES_GGEC_REPLACEMENT_ORTHOGRAPHY_SPELLING"),
    )
  }

  @Test
  fun testIsUnknownWordRuleSimpleReplaceFamily() {
    // ES_SIMPLE_REPLACE_* — anonymous-tier Spanish common-typo table that
    // carries issueType=misspelling but no MORFOLOGIK_/HUNSPELL_ prefix.
    assertTrue(LanguageToolRuleMatch.isUnknownWordRule("ES_SIMPLE_REPLACE_SIMPLE_ESTAVA"))
  }

  @Test
  fun testIsUnknownWordRuleNegatives() {
    // Null / empty / bare prefix — anchor sanity.
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule(null))
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule(""))
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("MORFOLOGIK"))

    // Grammar / punctuation / style rules that MUST NOT trigger "Add to dictionary".
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("QB_NEW_EN_OTHER"))
    assertFalse(
      LanguageToolRuleMatch.isUnknownWordRule(
        "QB_NEW_FR_OTHER_ERROR_IDS_REPLACEMENT_VERB_FORM",
      ),
    )
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("PLACE_DE_LA_VIRGULE"))
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("KOMMA_MAAR"))
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("VERB_COMMA_CONJUNCTION"))
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("AUX_ETRE_VCONJ"))
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("ZWEI_INFORMATIONSEINHEITEN_PRO_SATZ"))
  }

  // Build an AnnotatedText matching what ProgramAnnotatedTextBuilder produces for
  //   /*\n\nThis is a mistace\n\n*/\n
  // followed by a block of plain code, then another comment with prose. The
  // structure is what triggers Premium's QB orthography rule to extend its
  // match span into the trailing markup until the next TEXT segment.
  private fun buildAnnotatedTextLikeProgramFragment(): AnnotatedText {
    val builder = AnnotatedTextBuilder()
    builder.addMarkup("/*\n\n", "\n\n\n\n\n")
    builder.addText("This is a mistace")
    builder.addMarkup(
      "\n\n*/\n\n#include <config.h>\n\n#include \"lisp.h\"\n",
      "\n\n",
    )
    builder.addMarkup("/* ", "\n\n")
    builder.addText("Marker used within call-interactively to refer to point.")
    builder.addMarkup("  */\n", "\n\n")
    return builder.build()
  }

  @Test
  fun testClampToPosToTextSegmentEndTrimsOverextendedSpan() {
    // The exact bug from Premium QB_NEW_*_ORTHOGRAPHY: LT returns offset/length
    // that map to source[14..190] — covering "mistace" plus all the intervening
    // markup up to just before the next TEXT segment "Marker…". Clamp should
    // trim toPos back to the end of the TEXT segment containing fromPos
    // (mistace's segment ends at source offset 21 = 4 + len("This is a mistace")).
    val annotatedText: AnnotatedText = buildAnnotatedTextLikeProgramFragment()
    val clamped: Int = LanguageToolRuleMatch.clampToPosToTextSegmentEnd(annotatedText, 14, 190)
    assertEquals(21, clamped)
  }

  @Test
  fun testClampToPosToTextSegmentEndLeavesInSegmentRangeUnchanged() {
    // Legitimate multi-word match entirely inside a TEXT segment, e.g.
    // "a mistace" at source[12..21] within "This is a mistace". No clamping
    // should occur because the toPos doesn't cross the segment boundary.
    val annotatedText: AnnotatedText = buildAnnotatedTextLikeProgramFragment()
    val clamped: Int = LanguageToolRuleMatch.clampToPosToTextSegmentEnd(annotatedText, 12, 21)
    assertEquals(21, clamped)
  }

  @Test
  fun testClampToPosToTextSegmentEndDoesNotShrinkBelowToPos() {
    // toPos already smaller than segment end: clamp must not extend it.
    val annotatedText: AnnotatedText = buildAnnotatedTextLikeProgramFragment()
    val clamped: Int = LanguageToolRuleMatch.clampToPosToTextSegmentEnd(annotatedText, 14, 17)
    assertEquals(17, clamped)
  }

  @Test
  fun testClampToPosToTextSegmentEndFromPosInMarkupIsNoOp() {
    // If fromPos lands inside a MARKUP part (shouldn't happen for a real
    // spell-check match against user prose, but the helper should be defensive
    // and not produce surprising clamps). The trailing markup begins at
    // source[21] — pick a fromPos inside it.
    val annotatedText: AnnotatedText = buildAnnotatedTextLikeProgramFragment()
    val clamped: Int = LanguageToolRuleMatch.clampToPosToTextSegmentEnd(annotatedText, 25, 190)
    assertEquals(190, clamped)
  }

  @Test
  fun testClampToPosToTextSegmentEndClampsToNearestTextSegment() {
    // fromPos in the second TEXT segment ("Marker used…") — clamp should snap
    // to that segment's end, not to the first one. Segment "Marker…" starts at
    // source offset 21 + 39 + 3 = 63 (markup len 39 + opening "/* " len 3) and
    // is 56 chars long, ending at source[119]. A toPos beyond that gets
    // clamped to 119.
    val annotatedText: AnnotatedText = buildAnnotatedTextLikeProgramFragment()
    val markerSegmentStart =
      4 + "This is a mistace".length +
        "\n\n*/\n\n#include <config.h>\n\n#include \"lisp.h\"\n".length + "/* ".length
    val markerSegmentEnd =
      markerSegmentStart +
        "Marker used within call-interactively to refer to point.".length
    val clamped: Int =
      LanguageToolRuleMatch.clampToPosToTextSegmentEnd(
        annotatedText,
        markerSegmentStart + 1,
        markerSegmentEnd + 50,
      )
    assertEquals(markerSegmentEnd, clamped)
  }

  @Test
  fun testIsLineBreakOnlySpan() {
    assertTrue(LanguageToolRuleMatch.isLineBreakOnlySpan("\n"))
    assertTrue(LanguageToolRuleMatch.isLineBreakOnlySpan("\n\n \n"))
    assertFalse(LanguageToolRuleMatch.isLineBreakOnlySpan(""))
    assertFalse(LanguageToolRuleMatch.isLineBreakOnlySpan("  "))
    assertFalse(LanguageToolRuleMatch.isLineBreakOnlySpan("word\n"))
  }

  // Premium QB_NEW_EN_OTHER_ERROR_IDS_29 reports a missing period after an Org
  // title as a match on the line breaks that follow it ("\n\n\n\n" in the
  // plain text, suggestion "."). In the source, those line breaks enclose the
  // `#+filetags:` line and the headline stars.
  @Test
  fun testLineBreakOnlyPremiumMatchIsReducedToEmptyRange() {
    val code =
      "#+title: Compiling ltex-ls-plus\n#+filetags: :Computer:\n\n* Compiling ltex-ls-plus\n"
    val settings = Settings()
    val annotatedText: AnnotatedText =
      OrgAnnotatedTextBuilder("org").apply { setSettings(settings) }.addCode(code).build()
    val document = LtexTextDocumentItem(LtexLanguageServer(), "untitled:test.org", "org", 1, code)
    val fragment =
      AnnotatedTextFragment(annotatedText, CodeFragment("org", code, 0, settings), document)

    val plainFromPos: Int = annotatedText.plainText.indexOf("\n\n\n\n")
    val fromPos: Int = annotatedText.getOriginalTextPositionFor(plainFromPos, false)
    val toPos: Int = annotatedText.getOriginalTextPositionFor(plainFromPos + 4, true)
    assertEquals("Compiling ltex-ls-plus".length + "#+title: ".length, fromPos)
    assertTrue(code.substring(fromPos, toPos).contains("#+filetags:"))

    val match: LanguageToolRuleMatch =
      LanguageToolRuleMatch.fromLanguageTool(
        "QB_NEW_EN_OTHER_ERROR_IDS_29",
        null,
        fromPos,
        toPos,
        "Use hyphens correctly",
        listOf("."),
        RuleMatch.Type.Hint,
        fragment,
      )
    assertEquals(fromPos, match.fromPos)
    assertEquals(fromPos, match.toPos)

    // Outside the Premium rule families, the range is left as LanguageTool reported it.
    val otherMatch: LanguageToolRuleMatch =
      LanguageToolRuleMatch.fromLanguageTool(
        "SOME_RULE",
        null,
        fromPos,
        toPos,
        "Message",
        listOf("."),
        RuleMatch.Type.Hint,
        fragment,
      )
    assertEquals(toPos, otherMatch.toPos)
  }

  @Test
  fun testIsUnknownWordRuleDocumentedMisses() {
    // Known limitations — spell-check matches we deliberately do NOT catch
    // because their rule IDs contain neither ORTHOGRAPHY/SPELLING nor
    // SIMPLE_REPLACE. If LanguageTool changes the naming or we add an
    // issueType/Type-aware overload later, these assertions should flip to
    // assertTrue.
    //
    // AI_DE_MERGED_MATCH: observed on de-DE-x-simple-language Premium when a
    // cluster of misspellings is merged into one match.
    assertFalse(LanguageToolRuleMatch.isUnknownWordRule("AI_DE_MERGED_MATCH"))
    // QB_NEW_PT_OTHER_ERROR_IDS_REPLACEMENT_OTHER: observed on pt-BR Premium
    // for some misspellings routed under the generic _OTHER replacement tail.
    assertFalse(
      LanguageToolRuleMatch.isUnknownWordRule(
        "QB_NEW_PT_OTHER_ERROR_IDS_REPLACEMENT_OTHER",
      ),
    )
  }

  private fun buildLatexFragment(
    code: String,
    settings: Settings,
  ): AnnotatedTextFragment {
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("latex")
    builder.setSettings(settings)
    val annotatedText: AnnotatedText = builder.addCode(code).build()
    val document =
      LtexTextDocumentItem(LtexLanguageServer(), "untitled:test.tex", "latex", 1, code)
    return AnnotatedTextFragment(
      annotatedText,
      CodeFragment("latex", code, 0, settings),
      document,
      labels = builder.labels,
    )
  }

  // Positions in the labels appended to the text map back into their formulas.
  @Test
  fun testAppendedLabelPositionsMapToFormulas() {
    val code = "Es gilt \$v_\\text{min} = 1\$ und \$w_\\text{max}\$.\n"
    val fragment: AnnotatedTextFragment =
      buildLatexFragment(code, Settings(_languageShortCode = "de-DE"))
    val appended: AnnotatedText = fragment.withLabelsAppended().annotatedText
    // A label that does not end with punctuation gets a period, which has no
    // source: the positions below are those of the source.
    assertEquals("Es gilt Dummy0 und Dummy1. \n\nmin.\n\nmax.", appended.plainText)

    val textEnd: Int = code.length
    val minStart: Int = textEnd + 2
    val maxStart: Int = minStart + "min".length + 2

    assertEquals(Pair(3, 7), fragment.mapAppendedRange(3, 7))
    val minPos: Int = code.indexOf("min")
    val maxPos: Int = code.indexOf("max")
    assertEquals(Pair(minPos, minPos + 3), fragment.mapAppendedRange(minStart, minStart + 3))
    assertEquals(
      Pair(maxPos + 1, maxPos + 2),
      fragment.mapAppendedRange(maxStart + 1, maxStart + 2),
    )
    // From the text into the labels: cut at the end of the text.
    assertEquals(Pair(textEnd - 2, textEnd), fragment.mapAppendedRange(textEnd - 2, minStart + 1))
    // Across a separator, and the empty range Premium uses for a period after a label.
    assertEquals(null, fragment.mapAppendedRange(minStart + 1, maxStart + 1))
    assertEquals(null, fragment.mapAppendedRange(minStart + 3, minStart + 3))

    // A label that ends with punctuation gets no period.
    val commaCode = "Es gilt \$b \\text{wenn n\u00f6tig,}\$ hier.\n"
    assertEquals(
      "Es gilt Dummy0 hier. \n\nwenn n\u00f6tig,",
      buildLatexFragment(commaCode, Settings(_languageShortCode = "de-DE"))
        .withLabelsAppended()
        .annotatedText.plainText,
    )
  }

  @Test
  fun testPremiumMatchInLabelKeepsWholeWord() {
    val code = "Es gilt \$d_\\text{an exampple}\$.\n"
    val fragment: AnnotatedTextFragment =
      buildLatexFragment(code, Settings(_languageShortCode = "de-DE"))
    // The label's text is one TEXT part, as the prose is.
    assertEquals(
      listOf(listOf("an exampple")),
      fragment.labels.map { label -> label.annotatedText.parts.map { it.part } },
    )

    val checkedFragment: AnnotatedTextFragment = fragment.withLabelsAppended()
    val wordStart: Int = code.length + "\n\nan ".length
    val match: LanguageToolRuleMatch =
      LanguageToolRuleMatch.fromLanguageTool(
        "QB_NEW_DE_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING",
        null,
        wordStart,
        wordStart + "exampple".length,
        "Korrigiere das Wort",
        listOf("example"),
        RuleMatch.Type.Hint,
        checkedFragment,
      )
    assertEquals(wordStart + "exampple".length, match.toPos)
  }

  private fun matchFragment(
    fragment: AnnotatedTextFragment,
    from: String,
    to: String,
    message: String,
    suggestedReplacements: List<String>,
  ): LanguageToolRuleMatch {
    val code: String = fragment.codeFragment.code
    return LanguageToolRuleMatch.fromLanguageTool(
      "SOME_RULE",
      null,
      code.indexOf(from),
      code.indexOf(to) + to.length,
      message,
      suggestedReplacements,
      RuleMatch.Type.Hint,
      fragment,
    )
  }

  // A suggestion that repeats a placeholder gets the formula back, and one that
  // drops the placeholder of a formula inside the match is not offered.
  @Test
  fun testPlaceholdersAreRestoredInSuggestions() {
    val settings =
      Settings(
        _languageShortCode = "de-DE",
        _languageToolHttpServerUri = "https://api.languagetoolplus.com",
        _languageToolOrgUsername = "user",
        _languageToolOrgApiKey = "key",
      )
    val fragment: AnnotatedTextFragment =
      buildLatexFragment("Unter dem Winkel \$\\alpha\$ ist es klein.\n", settings)
    assertEquals("Unter dem Winkel KiloTango0 ist es klein. ", fragment.annotatedText.plainText)

    val match: LanguageToolRuleMatch =
      matchFragment(
        fragment,
        "dem",
        "\$\\alpha\$",
        "Meinten Sie 'unter dem Winkel KiloTango0'?",
        listOf("dem Winkel KiloTango0,", "dem Winkel α", "den Winkel KiloTango0"),
      )
    assertEquals(
      listOf("dem Winkel \$\\alpha\$,", "den Winkel \$\\alpha\$"),
      match.suggestedReplacements,
    )
    assertEquals("Meinten Sie 'unter dem Winkel \$\\alpha\$'?", match.message)

    // A match outside the formula keeps every suggestion.
    val otherMatch: LanguageToolRuleMatch =
      matchFragment(fragment, "klein", "klein", "Message", listOf("kleiner", "groß"))
    assertEquals(listOf("kleiner", "groß"), otherMatch.suggestedReplacements)
  }

  // The plain text of a formula can hold punctuation after the placeholder, or
  // two placeholders. Without Premium, the placeholders are `Dummy` and `Ina`.
  @Test
  fun testPlaceholdersAreRestoredWithPunctuationAndPairs() {
    val fragment: AnnotatedTextFragment =
      buildLatexFragment(
        "We use \$x.\$ Then \\ref{a}\$y\$ holds.\n",
        Settings(_languageShortCode = "en-US"),
      )
    assertEquals("We use Ina0. Then Dummy1Dummy2 holds. ", fragment.annotatedText.plainText)

    val match: LanguageToolRuleMatch =
      matchFragment(fragment, "use", "\$x.\$", "Message", listOf("used Ina0.", "used Ina0"))
    assertEquals(listOf("used \$x.\$", "used \$x.\$"), match.suggestedReplacements)

    val pairMatch: LanguageToolRuleMatch =
      matchFragment(
        fragment,
        "Then",
        "\$y\$",
        "Message",
        listOf("Then Dummy1Dummy2,", "Then Dummy1"),
      )
    assertEquals(listOf("Then \\ref{a}\$y\$,"), pairMatch.suggestedReplacements)
  }

  // A citation is sent as `[0]`. A suggestion that keeps it gets the citation
  // back. One that has it outside the match, or cuts it, is not offered, as
  // applying it would write `[0]` or `0]` into the source.
  @Test
  fun testCitationPlaceholdersAreRestoredInSuggestions() {
    val fragment: AnnotatedTextFragment =
      buildLatexFragment(
        "They have been designed~\\cite{a}, but not tested.\n",
        Settings(_languageShortCode = "en-US"),
      )
    assertEquals(
      "They have been designed\u00a0[0], but not tested. ",
      fragment.annotatedText.plainText,
    )

    val match: LanguageToolRuleMatch =
      matchFragment(fragment, "designed", "\\cite{a}", "Message", listOf("designed as [0]"))
    assertEquals(listOf("designed as ~\\cite{a}"), match.suggestedReplacements)

    val wordMatch: LanguageToolRuleMatch =
      matchFragment(fragment, "designed", "designed", "Message", listOf("designed as [0]"))
    assertEquals(emptyList(), wordMatch.suggestedReplacements)

    val cutMatch: LanguageToolRuleMatch =
      matchFragment(fragment, "\\cite{a}", ",", "Message", listOf("0],"))
    assertEquals(emptyList(), cutMatch.suggestedReplacements)
  }
}
