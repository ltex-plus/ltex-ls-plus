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
  // Returns the suggestions with the placeholders replaced by their source.
  // Drops a suggestion that lacks a placeholder of a markup part inside the
  // match range, as applying it would delete that markup from the source.
  fun restoreInReplacements(
    replacements: List<String>,
    placeholders: List<AnnotatedTextFragment.Placeholder>,
    fromPos: Int,
    toPos: Int,
  ): List<String> {
    if (placeholders.isEmpty()) return replacements

    val coveredWords: List<String> =
      placeholders
        .filter { (it.fromPos < toPos) && (it.toPos > fromPos) }
        .flatMap { it.words }

    return replacements
      .filter { replacement: String ->
        coveredWords.all { getRegex(it).containsMatchIn(replacement) }
      }.map { restore(it, placeholders) }
  }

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

  // `Dummy1` must not match the start of `Dummy12`.
  private fun getRegex(text: String): Regex = Regex(Regex.escape(text) + "(?![0-9])")
}
