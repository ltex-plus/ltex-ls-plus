/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.server.LtexTextDocumentItem
import org.bsplines.ltexls.tools.I18n
import org.bsplines.ltexls.tools.Logging
import org.bsplines.ltexls.tools.Tools
import org.eclipse.lsp4j.Range
import org.languagetool.markup.AnnotatedText
import org.languagetool.markup.TextPart
import org.languagetool.rules.RuleMatch

data class LanguageToolRuleMatch(
  val ruleId: String?,
  val sentence: String?,
  val fromPos: Int,
  val toPos: Int,
  val message: String,
  val suggestedReplacements: List<String>,
  val type: RuleMatch.Type,
  val languageShortCode: String,
) {
  fun isIntersectingWithRange(
    range: Range,
    document: LtexTextDocumentItem,
  ): Boolean =
    Tools.areRangesIntersecting(
      Range(document.convertPosition(this.fromPos), document.convertPosition(this.toPos)),
      range,
    )

  fun isUnknownWordRule(): Boolean = isUnknownWordRule(this.ruleId)

  fun isCapitalizationRule(): Boolean = isCapitalizationRule(this.ruleId)

  companion object {
    private val TWO_OR_MORE_SPACES_REGEX = Regex("[ \n]{2,}")

    fun fromLanguageTool(
      match: RuleMatch,
      annotatedTextFragment: AnnotatedTextFragment,
    ): LanguageToolRuleMatch =
      fromLanguageTool(
        match.rule?.id,
        match.sentence?.text,
        match.fromPos,
        match.toPos,
        match.message,
        match.suggestedReplacements,
        match.type,
        annotatedTextFragment,
      )

    fun fromLanguageTool(
      jsonMatch: JsonObject,
      annotatedTextFragment: AnnotatedTextFragment,
    ): LanguageToolRuleMatch {
      val fromPos: Int = jsonMatch.get("offset").asInt
      val suggestedReplacements = ArrayList<String>()

      for (replacement: JsonElement in jsonMatch.get("replacements").asJsonArray) {
        suggestedReplacements.add(replacement.asJsonObject.get("value").asString)
      }

      return fromLanguageTool(
        jsonMatch
          .get("rule")
          .asJsonObject
          .get("id")
          .asString,
        jsonMatch.get("sentence").asString,
        fromPos,
        fromPos + jsonMatch.get("length").asInt,
        jsonMatch.get("message").asString,
        suggestedReplacements,
        RuleMatch.Type.Hint,
        annotatedTextFragment,
      )
    }

    @Suppress("LongParameterList")
    fun fromLanguageTool(
      ruleId: String?,
      sentence: String?,
      fromPos: Int,
      toPos: Int,
      languageToolMessage: String,
      suggestedReplacements: List<String>,
      type: RuleMatch.Type,
      annotatedTextFragment: AnnotatedTextFragment,
    ): LanguageToolRuleMatch {
      // Premium QB_NEW_*_ORTHOGRAPHY (and sibling AI_*) rules occasionally
      // extend the reported match span past the misspelled word, through any
      // intervening markup, up to the start of the next TEXT segment in the
      // annotated text. The intent on LT's side is to enforce sentence
      // termination; the side effect on ours is a diagnostic range that spans
      // many lines of source code, and a quickfix whose TextEdit replaces all
      // that intervening content. Clamp the reported `toPos` to the end of
      // the TEXT segment that contains `fromPos` so the range stays within
      // the prose the user actually wrote. Gated on the same rule-family
      // predicate as the dictionary-normalization path (cadea8a4) so
      // non-Premium traffic is bit-for-bit unchanged.
      //
      // The same rule families also report a missing period at the end of a
      // line (e.g. after an Org title or headline) as a match on the line
      // breaks alone, with "." as the suggestion. Mapped back to the source,
      // those line breaks can enclose whole lines of markup (an Org
      // `#+filetags:` line between a title and a headline), so the diagnostic
      // underlines them and the quick fix replaces them with ".". Such a match
      // is reduced to an empty range at its start, the end of the prose line,
      // where the quick fix inserts the suggestion.
      val clampedToPos: Int =
        if (!isPremiumPunctuationAdjacentSpanRule(ruleId)) {
          toPos
        } else if (
          isLineBreakOnlySpan(annotatedTextFragment.getSubstringOfPlainText(fromPos, toPos))
        ) {
          fromPos
        } else {
          clampToPosToTextSegmentEnd(annotatedTextFragment.annotatedText, fromPos, toPos)
        }

      val messageBuilder = StringBuilder()

      if (isUnknownWordRule(ruleId)) {
        messageBuilder.append("'")
        messageBuilder.append(annotatedTextFragment.getSubstringOfPlainText(fromPos, clampedToPos))
        messageBuilder.append("': ")
      }

      messageBuilder.append(languageToolMessage)
      val placeholders: List<AnnotatedTextFragment.Placeholder> =
        annotatedTextFragment.placeholders
      val message =
        PlaceholderRestorer
          .restore(messageBuilder.toString(), placeholders)
          .replace(TWO_OR_MORE_SPACES_REGEX, " ")
          .trim()

      val restoredReplacements: List<String> =
        PlaceholderRestorer.restoreInReplacements(
          suggestedReplacements,
          placeholders,
          fromPos,
          clampedToPos,
          annotatedTextFragment.getSubstringOfPlainText(fromPos, clampedToPos),
        )

      // When a diagnostic offers no replacement, this log line says whether
      // LanguageTool sent none or the server dropped them.
      if (restoredReplacements.size < suggestedReplacements.size) {
        Logging.LOGGER.fine(
          I18n.format(
            "droppedSuggestions",
            suggestedReplacements.size - restoredReplacements.size,
            suggestedReplacements.size,
            ruleId,
            annotatedTextFragment.getSubstringOfPlainText(fromPos, clampedToPos),
            suggestedReplacements,
          ),
        )
      }

      return LanguageToolRuleMatch(
        ruleId,
        sentence,
        fromPos,
        clampedToPos,
        message,
        restoredReplacements,
        type,
        annotatedTextFragment.codeFragment.languageShortCode,
      )
    }

    // Walks the annotated text's parts in document order, accumulating source
    // offsets. If `fromPos` falls inside a TEXT part, returns
    // `min(toPos, endOfThatTextPart)`. Otherwise (fromPos is inside markup, or
    // past the end) returns `toPos` unchanged. TEXT and MARKUP parts each
    // contribute their literal length to source offsets; FAKE_CONTENT exists
    // only in plain text and contributes zero. The walk costs O(parts) per
    // match but only runs on the gated Premium rule families.
    internal fun clampToPosToTextSegmentEnd(
      annotatedText: AnnotatedText,
      fromPos: Int,
      toPos: Int,
    ): Int {
      var sourcePos = 0
      for (part: TextPart in annotatedText.parts) {
        val sourceLen: Int = if (part.type == TextPart.Type.FAKE_CONTENT) 0 else part.part.length
        val nextSourcePos: Int = sourcePos + sourceLen
        if ((part.type == TextPart.Type.TEXT) && (fromPos in sourcePos until nextSourcePos)) {
          return if (toPos > nextSourcePos) nextSourcePos else toPos
        }
        sourcePos = nextSourcePos
      }
      return toPos
    }

    // True if the matched plain text is whitespace that includes a line break.
    // Whitespace within a line (e.g. a doubled space) is a real match on the
    // text and keeps its range.
    internal fun isLineBreakOnlySpan(matchedPlainText: String): Boolean =
      matchedPlainText.isBlank() && matchedPlainText.contains('\n')

    // Name parses as "is this a rule [that flags an] unknown word", not
    // "is this an unknown [word rule]". The "unknown" refers to the *word*
    // being unknown to LanguageTool (i.e. a spell-check match) — not to the
    // rule being unknown to us. Returns true for spell-check rule families
    // (Morfologik, Hunspell, language-specific _SPELLER_/_SPELLING_ rules,
    // Slovak gender-suffix rules, Premium ORTHOGRAPHY rules, common-typo
    // _SIMPLE_REPLACE_ rules); false for grammar/style/punctuation rules.
    //
    // A clearer name would be `isSpellCheckRule` — not renamed because it
    // would touch every call site and review burden outweighs the
    // readability gain. Leaving the rename as a note in case someone has
    // reason to revisit naming in this file.
    fun isUnknownWordRule(ruleId: String?): Boolean =
      (
        (ruleId != null) &&
          (
            ruleId.startsWith("MORFOLOGIK_") ||
              ruleId.startsWith("HUNSPELL_") ||
              ruleId.endsWith("_SPELLER_RULE") ||
              ruleId.endsWith("_SPELLING_RULE") ||
              (ruleId == "MUZSKY_ROD_NEZIV_A") ||
              (ruleId == "ZENSKY_ROD_A") ||
              (ruleId == "STREDNY_ROD_A") ||
              // Premium/HTTP rule families emitted by api.languagetoolplus.com that
              // don't use the legacy MORFOLOGIK_/HUNSPELL_ prefixes but consistently
              // carry ORTHOGRAPHY in the rule id for spell-check matches (e.g.
              // QB_NEW_EN_ORTHOGRAPHY_ERROR_IDS_1,
              // QB_NEW_DE_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_SPELLING,
              // AI_DE_GGEC_REPLACEMENT_ORTHOGRAPHY_SPELL).
              ruleId.contains("ORTHOGRAPHY") ||
              // Anonymous-tier common-typo rules such as ES_SIMPLE_REPLACE_SIMPLE_ESTAVA.
              ruleId.contains("_SIMPLE_REPLACE_")
          )
      )

    // Whether a rule asks for a capital or a small letter. In German, LanguageTool
    // Premium names these rules like its spelling rules
    // (QB_NEW_DE_OTHER_ERROR_IDS_REPLACEMENT_ORTHOGRAPHY_LOWERCASE and
    // _UPPERCASE), so isUnknownWordRule is true for them. Labels, where spelling
    // is always checked, use this to leave them to ltex.labels.disabledRules. The
    // English rules (QB_NEW_EN_CAPITALIZE_ERROR_IDS_6, _DECAPITALIZE_) are not
    // spelling rules and are matched too.
    fun isCapitalizationRule(ruleId: String?): Boolean =
      (ruleId != null) &&
        (
          ruleId.endsWith("_LOWERCASE") ||
            ruleId.endsWith("_UPPERCASE") ||
            ruleId.contains("CAPITALIZE")
        )

    // Premium HTTP rule families (QB_NEW_*, AI_*) sometimes emit spell-check
    // spans that include adjacent punctuation, e.g. `amazng!` (length 7),
    // `"amazng"` (length 8), or multi-word collapses like `recieved teh`.
    // MORFOLOGIK_*, HUNSPELL_*, and *_SPELLER_RULE always emit bare
    // single-word spans, so for those rule families a stored bare-word entry
    // already matches verbatim and no normalization is needed.
    //
    // The dictionary add path (CodeActionProvider.getAddWordToDictionaryCodeAction)
    // consults this predicate to decide whether to normalize the span before
    // persisting, so the on-disk entry is the bare word. (The former check-path
    // lookup is gone: dictionary words are now masked out of the text before
    // LanguageTool sees them — see DictionaryMasker.) Mirrors the rule-family
    // allowlist convention used by isUnknownWordRule above; if Premium adds new
    // rule families that include adjacent punctuation, extend this allowlist
    // accordingly.
    fun isPremiumPunctuationAdjacentSpanRule(ruleId: String?): Boolean =
      (ruleId != null) &&
        (ruleId.startsWith("QB_NEW_") || ruleId.startsWith("AI_"))
  }
}
