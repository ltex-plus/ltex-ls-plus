/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import org.bsplines.ltexls.parsing.AnnotatedTextFragment

// LanguageTool checks placeholders such as `Dummy3` where the source has a
// formula or other markup, and its suggestions and messages repeat them. A
// quick fix writes its suggestion over the source range of the match, so a
// suggestion containing `Dummy3` would replace the formula with the word
// `Dummy3`. These functions put the source of the markup back in place of its
// placeholder. Each placeholder has its own number, so it names one markup part.
internal object PlaceholderRestorer {
  // Returns the suggestions with the placeholders of the markup parts inside the
  // match range replaced by their source. Drops a suggestion that lacks one of
  // these placeholders, as applying it would delete that markup from the
  // source. Also drops a suggestion that still contains a placeholder after
  // that, as applying it would write the placeholder into the source: one of a
  // markup part outside the match range, or the placeholders of one markup part
  // that the suggestion separates. `matchedText` is the plain text of the match.
  fun restoreInReplacements(
    replacements: List<String>,
    placeholders: List<AnnotatedTextFragment.Placeholder>,
    fromPos: Int,
    toPos: Int,
    matchedText: String,
  ): List<String> {
    if (placeholders.isEmpty()) return replacements

    val coveredPlaceholders: List<AnnotatedTextFragment.Placeholder> =
      placeholders.filter { it.overlaps(fromPos, toPos) }
    val coveredWords: List<String> = coveredPlaceholders.flatMap { it.words }
    val allWords: List<String> = placeholders.flatMap { it.words }

    return replacements
      .filter { replacement: String ->
        coveredWords.all { containsWord(replacement, it) } &&
          !addsPlaceholderNumber(replacement, matchedText, coveredWords)
      }.map { restore(it, coveredPlaceholders) }
      .filter { replacement: String ->
        allWords.none { containsWord(replacement, it) }
      }
  }

  // Whether the suggestion holds the number of a placeholder more often outside
  // the placeholder than the matched text does. LanguageTool Premium reads
  // `Ina353 kHz` as the number 353 and suggests `Ina353 at 353 kHz`: applying it
  // would write `353` into the source.
  private fun addsPlaceholderNumber(
    replacement: String,
    matchedText: String,
    words: List<String>,
  ): Boolean {
    val replacementOutsideWords: String = removeWords(replacement, words)
    val matchedTextOutsideWords: String = removeWords(matchedText, words)

    val numbers: List<String> = words.flatMap { NUMBER_REGEX.findAll(it).map { it.value } }

    return numbers.any { number: String ->
      val numberRegex = Regex("(?<![0-9])$number(?![0-9])")
      numberRegex.findAll(replacementOutsideWords).count() >
        numberRegex.findAll(matchedTextOutsideWords).count()
    }
  }

  private fun removeWords(
    text: String,
    words: List<String>,
  ): String =
    words.fold(text) { result: String, word: String -> getRegex(word).replace(result, " ") }

  // Replaces each placeholder in the text with the source of its markup part.
  // The plain text of a markup part can hold more than the placeholder, such as
  // the comma after a displayed equation (`Dummy3, `), or two placeholders. The
  // whole plain text is replaced if the text contains it, otherwise the
  // placeholder alone if it is the only one in that plain text.
  fun restore(
    text: String,
    placeholders: List<AnnotatedTextFragment.Placeholder>,
  ): String {
    var result: String = text

    for (placeholder: AnnotatedTextFragment.Placeholder in placeholders) {
      if (placeholder.words.none { it in result }) continue

      val code: String = Regex.escapeReplacement(placeholder.code.trim())
      val plainTextRegex: Regex = getRegex(placeholder.plainText.trim())

      if (plainTextRegex.containsMatchIn(result)) {
        result = plainTextRegex.replace(result, code)
      } else if (placeholder.words.size == 1) {
        result = getRegex(placeholder.words[0]).replace(result, code)
      }
    }

    return result
  }

  private fun containsWord(
    text: String,
    word: String,
  ): Boolean = (word in text) && getRegex(word).containsMatchIn(text)

  // A placeholder has one number, a citation one or two: `[3]`, `[3, 4]`.
  private val NUMBER_REGEX = Regex("[0-9]+")

  // `Dummy1` must not match the start of `Dummy12`.
  private fun getRegex(text: String): Regex = Regex(Regex.escape(text) + "(?![0-9])")
}
