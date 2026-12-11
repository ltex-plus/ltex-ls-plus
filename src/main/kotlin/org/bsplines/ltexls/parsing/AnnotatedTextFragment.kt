/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing

import org.bsplines.ltexls.server.LtexTextDocumentItem
import org.bsplines.ltexls.tools.I18n
import org.bsplines.ltexls.tools.Logging
import org.languagetool.markup.AnnotatedText
import org.languagetool.markup.AnnotatedTextBuilder
import org.languagetool.markup.TextPart

class AnnotatedTextFragment(
  val annotatedText: AnnotatedText,
  val codeFragment: CodeFragment,
  val document: LtexTextDocumentItem,
  // Accepted words the builder discovered while parsing this fragment (Typst
  // abbreviation labels), which are not in Settings and so cannot be looked up
  // by language. A set of entries is position-free, which is why it is carried
  // rather than a set of offsets: it survives the paragraph slicing and merging
  // that would invalidate stored positions.
  val additionalDictionary: Set<String> = emptySet(),
  // Text inside formulas, such as `max` in `$v_\\text{max}$`, and the text of
  // inline footnotes in Org, in document order. The formula or footnote does not
  // split the sentence, and its labels are checked as paragraphs appended after
  // the text; see withLabelsAppended.
  val labels: List<Label> = emptyList(),
) {
  private var plainText: String? = null

  // Computed on the first call to getSubstringOfPlainText and kept for later calls.
  private val segments: List<Segment> by lazy { getSegments(this.annotatedText.parts) }

  // Matched against the *collapsed* entry forms, exactly as the configured
  // dictionary is, so a multi-word label joined by the builder is recognized too.
  private val additionalEntryMatcher: DictionaryMasker by lazy {
    DictionaryMasker(
      this.additionalDictionary.mapTo(mutableSetOf()) { DictionaryMasker.collapseSeparators(it) },
    )
  }

  // The markup parts that the builder replaced by numbered placeholders, such as
  // a formula replaced by `Dummy3`, in document order.
  val placeholders: List<Placeholder> by lazy { getPlaceholders(this.annotatedText.parts) }

  fun isAdditionalDictionaryEntry(word: String): Boolean =
    this.additionalDictionary.isNotEmpty() && this.additionalEntryMatcher.isEntry(word)

  // Returns the plain text between two source positions, such as the word a
  // match covers. The positions are relative to this fragment's annotated text.
  fun getSubstringOfPlainText(
    fromPos: Int,
    toPos: Int,
  ): String {
    val label: Label? = getInnermostLabel(fromPos, toPos)

    if (label != null) {
      val labelText: AnnotatedText = label.annotatedText
      return labelText.plainText.substring(
        getPlainTextPosition(labelText, fromPos - label.fromPos, false),
        getPlainTextPosition(labelText, toPos - label.fromPos, true),
      )
    }

    val plainText: String =
      this.plainText ?: run {
        val plainText = this.annotatedText.plainText
        this.plainText = plainText
        plainText
      }

    val plainTextFromPos: Int = getPlainTextPosition(this.segments, fromPos, false)
    val plainTextToPos: Int = getPlainTextPosition(this.segments, toPos, true)

    return if (plainTextFromPos <= plainTextToPos) {
      plainText.substring(plainTextFromPos, plainTextToPos)
    } else {
      Logging.LOGGER.warning(
        I18n.format(
          "couldNotDeterminePlainTextPositions",
          fromPos,
          toPos,
          plainTextFromPos,
          plainTextToPos,
        ),
      )
      ""
    }
  }

  // Whether a source range overlaps a placeholder, such as `Dummy3` for a formula.
  // A range inside a label, the text inside a formula, overlaps the formula's
  // placeholder in the text, so it is compared with the label's own placeholders.
  fun overlapsPlaceholder(
    fromPos: Int,
    toPos: Int,
  ): Boolean {
    val label: Label =
      getInnermostLabel(fromPos, toPos)
        ?: return this.placeholders.any { it.overlaps(fromPos, toPos) }
    return label.placeholders.any { it.overlaps(fromPos - label.fromPos, toPos - label.fromPos) }
  }

  // The innermost label that contains a source range, or null if it lies in the
  // text. Labels can nest: the text of an Org footnote is a label, and a formula
  // in it adds its own labels, which come after the footnote's in this.labels.
  private fun getInnermostLabel(
    fromPos: Int,
    toPos: Int,
  ): Label? = this.labels.lastOrNull { (fromPos >= it.fromPos) && (toPos <= it.toPos) }

  // The length of the text that a check sends to LanguageTool for this fragment: its plain text
  // and the labels appended to it (see withLabelsAppended). A request is limited by this length,
  // not by the plain text alone (ltex.maxRequestSize, and the limit of LanguageTool Premium).
  // Computed once: the fragment does not change, and batching reads it for every paragraph.
  val requestLength: Int by lazy { withLabelsAppended().annotatedText.plainText.length }

  // Returns a fragment whose text has the labels appended, each after a blank
  // line, so one request checks both. Positions in the appended part lie past
  // the end of this fragment's source; mapAppendedRange maps them back.
  //
  // A label that does not end with punctuation gets a period that exists only in
  // the text sent to LanguageTool. Without it, LanguageTool Premium reads a label
  // as running on into the next one across the blank line, and misses mistakes
  // in the labels that follow.
  fun withLabelsAppended(): AnnotatedTextFragment {
    if (this.labels.isEmpty()) return this

    val annotatedTexts: List<AnnotatedText> =
      listOf(this.annotatedText) +
        this.labels.flatMap { label: Label ->
          val labelText: String = label.annotatedText.plainText
          if (labelText.trimEnd().lastOrNull() in LABEL_END_PUNCTUATION) {
            listOf(LABEL_SEPARATOR, label.annotatedText)
          } else {
            listOf(LABEL_SEPARATOR, label.annotatedText, LABEL_PERIOD)
          }
        }

    return AnnotatedTextFragment(
      AnnotatedTextSlicer.mergeAnnotatedTexts(annotatedTexts),
      this.codeFragment,
      this.document,
      this.additionalDictionary,
    )
  }

  // Whether a source position in the text returned by withLabelsAppended lies
  // in an appended label that ltex.labels.disabledRules applies to, that is, one
  // not checked as prose.
  fun isInAppendedLabelWithLabelRules(pos: Int): Boolean {
    var labelStart: Int = getSourceLength(this.annotatedText)
    if (pos < labelStart) return false

    for (label: Label in this.labels) {
      labelStart += LABEL_SEPARATOR_TEXT.length
      val labelEnd: Int = labelStart + label.sourceLength
      if (pos <= labelEnd) return !label.isProse
      labelStart = labelEnd
    }

    return false
  }

  // Maps a source range in the text returned by withLabelsAppended to this
  // fragment's source. A range in a label maps to that label's position inside
  // its formula. A range that starts in the text and ends in the labels is cut
  // at the end of the text. Returns null for a range that spans a separator, and
  // for an empty range at the end of a label: Premium asks for a period after
  // each label on the blank line that follows it (see
  // LanguageToolRuleMatch.isLineBreakOnlySpan), but a label is not a sentence.
  fun mapAppendedRange(
    fromPos: Int,
    toPos: Int,
  ): Pair<Int, Int>? {
    val textEnd: Int = getSourceLength(this.annotatedText)
    if (toPos <= textEnd) return Pair(fromPos, toPos)
    if (fromPos < textEnd) return Pair(fromPos, textEnd)

    var labelStart: Int = textEnd

    for (label: Label in this.labels) {
      labelStart += LABEL_SEPARATOR_TEXT.length
      val labelEnd: Int = labelStart + label.sourceLength

      if ((fromPos == labelEnd) && (toPos == labelEnd)) return null

      if ((fromPos >= labelStart) && (toPos <= labelEnd)) {
        return Pair(label.fromPos + fromPos - labelStart, label.fromPos + toPos - labelStart)
      }

      labelStart = labelEnd
    }

    return null
  }

  // Text inside a formula, converted like the text around the formula, or the
  // text of an inline footnote. fromPos is the source position of its first
  // character, relative to this fragment's annotated text; its source is the
  // formula's or footnote's source from there. A label with isProse, such as a
  // footnote, is checked with all rules; ltex.labels.disabledRules applies to
  // the others.
  class Label(
    val fromPos: Int,
    val annotatedText: AnnotatedText,
    val isProse: Boolean = false,
  ) {
    val sourceLength: Int = getSourceLength(annotatedText)
    val toPos: Int = fromPos + sourceLength
    val placeholders: List<Placeholder> by lazy { getPlaceholders(this.annotatedText.parts) }

    fun shifted(offset: Int): Label = Label(this.fromPos + offset, this.annotatedText, this.isProse)
  }

  // A markup part and the plain text it was replaced by, which contains one or
  // more placeholder words. The positions are the source range of the markup
  // part, relative to this fragment's annotated text.
  data class Placeholder(
    val fromPos: Int,
    val toPos: Int,
    val code: String,
    val plainText: String,
    val words: List<String>,
  ) {
    fun overlaps(
      fromPos: Int,
      toPos: Int,
    ): Boolean = (this.fromPos < toPos) && (this.toPos > fromPos)
  }

  companion object {
    private const val LABEL_SEPARATOR_TEXT = "\n\n"
    private val LABEL_SEPARATOR: AnnotatedText =
      AnnotatedTextBuilder().addText(LABEL_SEPARATOR_TEXT).build()

    // The period after a label, with no source.
    private val LABEL_PERIOD: AnnotatedText = AnnotatedTextBuilder().addMarkup("", ".").build()
    private val LABEL_END_PUNCTUATION: Set<Char> = setOf('.', '!', '?', ':', ';', ',')

    // TEXT and MARKUP parts are source; FAKE_CONTENT exists only in the plain text.
    fun getSourceLength(annotatedText: AnnotatedText): Int =
      annotatedText.parts.sumOf {
        if (it.type == TextPart.Type.FAKE_CONTENT) 0 else it.part.length
      }

    private fun getPlaceholders(parts: List<TextPart>): List<Placeholder> {
      val placeholders = ArrayList<Placeholder>()
      var sourcePos = 0

      for ((i: Int, part: TextPart) in parts.withIndex()) {
        if (part.type == TextPart.Type.FAKE_CONTENT) continue

        if (
          (part.type == TextPart.Type.MARKUP) &&
          (i + 1 < parts.size) &&
          (parts[i + 1].type == TextPart.Type.FAKE_CONTENT)
        ) {
          val plainText: String = parts[i + 1].part
          val words: List<String> =
            DummyGenerator.NUMBERED_DUMMY_REGEX
              .findAll(plainText)
              .map { it.value }
              .toList()

          if (words.isNotEmpty()) {
            placeholders.add(
              Placeholder(sourcePos, sourcePos + part.part.length, part.part, plainText, words),
            )
          }
        }

        sourcePos += part.part.length
      }

      return placeholders
    }

    // Maps a source position to a plain-text position by walking the parts in
    // order. A TEXT part has the same length in the source and in the plain text,
    // so a position inside it maps one to one. A MARKUP part has its own length in
    // the source and the length of the FAKE_CONTENT that follows it (if any) in
    // the plain text. A position inside a markup part maps to the start of its
    // plain text for the start of a range, and to the end for the end of a range.
    // A markup part with no source, such as the "Dummy0" that AnnotatedTextSlicer
    // leaves when it cuts a paragraph inside a markup part, is skipped.
    //
    // An earlier version interpolated between the mapping points of an inverted
    // AnnotatedText. LanguageTool's AnnotatedTextBuilder keeps one mapping point
    // per position, so a markup part with no source added none, and the quoted
    // word after it was shifted (ltex-plus/ltex-ls-plus#226).
    fun getPlainTextPosition(
      annotatedText: AnnotatedText,
      sourcePos: Int,
      isToPos: Boolean,
    ): Int = getPlainTextPosition(getSegments(annotatedText.parts), sourcePos, isToPos)

    private fun getPlainTextPosition(
      segments: List<Segment>,
      sourcePos: Int,
      isToPos: Boolean,
    ): Int {
      var sourceStart = 0
      var plainStart = 0

      for (segment: Segment in segments) {
        val sourceEnd: Int = sourceStart + segment.sourceLength
        val isInSegment: Boolean =
          if (isToPos) (sourcePos <= sourceEnd) else (sourcePos < sourceEnd)

        if (isInSegment) {
          val offset: Int = sourcePos - sourceStart
          return plainStart +
            when {
              segment.isText -> offset
              isToPos && (offset > 0) -> segment.plainLength
              else -> 0
            }
        }

        sourceStart = sourceEnd
        plainStart += segment.plainLength
      }

      return plainStart
    }

    // A TEXT part, or a MARKUP part together with the FAKE_CONTENT that follows it.
    private data class Segment(
      val sourceLength: Int,
      val plainLength: Int,
      val isText: Boolean,
    )

    private fun getSegments(parts: List<TextPart>): List<Segment> {
      val segments = ArrayList<Segment>()
      var i = 0

      while (i < parts.size) {
        val part: TextPart = parts[i]

        when (part.type) {
          TextPart.Type.TEXT -> {
            segments.add(Segment(part.part.length, part.part.length, true))
          }

          TextPart.Type.MARKUP -> {
            var plainLength = 0
            if ((i + 1 < parts.size) && (parts[i + 1].type == TextPart.Type.FAKE_CONTENT)) {
              i++
              plainLength = parts[i].part.length
            }
            segments.add(Segment(part.part.length, plainLength, false))
          }

          TextPart.Type.FAKE_CONTENT -> {
            segments.add(Segment(0, part.part.length, false))
          }

          null -> {}
        }

        i++
      }

      return segments
    }
  }
}
