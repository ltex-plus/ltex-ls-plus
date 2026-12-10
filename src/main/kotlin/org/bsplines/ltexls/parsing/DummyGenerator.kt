/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing

class DummyGenerator private constructor(
  val plural: Boolean = false,
  val vowel: Boolean = false,
) {
  fun generate(
    language: String,
    number: Int,
    vowel: Boolean = false,
    languageToolPremium: Boolean = false,
  ): String {
    val lang = language.lowercase()
    val word: String? =
      (if (this.plural) PLURAL_WORDS else SINGULAR_WORDS)
        .entries
        .firstOrNull { lang.startsWith(it.key) }
        ?.value

    return when {
      languageToolPremium && !this.plural && lang.startsWith("de") -> {
        "$PREMIUM_GERMAN_DUMMY_WORD$number"
      }

      this.plural && lang.startsWith("de") -> {
        "Dummys"
      }

      word != null -> {
        "$word$number"
      }

      this.plural -> {
        "Dummies"
      }

      vowel || this.vowel -> {
        "$VOWEL_DUMMY_WORD$number"
      }

      else -> {
        "$DUMMY_WORD$number"
      }
    }
  }

  companion object {
    // The German singular placeholder when checking with LanguageTool Premium.
    // With `Dummy<n>` and `Ina<n>`, the German Premium rules reported the
    // placeholder itself: as a number missing its unit (`Ina11` -> `11 cm`), as
    // a garbled symbol (`Ina17` -> `I₁₇`), or by asking for words around it to
    // be added or moved. They read a word with two capitals and a number as the
    // name of a symbol and leave it alone. German has no a/an distinction, so
    // it needs no vowel variant. `AlphaTango` did less well: `AlphaTango19min`
    // was split into `Alpha Tango19 min`, and `unter dem Winkel AlphaTango43`
    // became `α`, as `Ina43` did; `KiloTango` drew neither.
    //
    // Only for Premium: the open-source German speller does not know the word
    // and reports `KiloTango` without its number. That span can map back to an
    // empty range in the source, which LanguageTool rejects by failing the
    // whole check (HTTP 500 on the free and self-hosted servers, an exception in
    // the bundled one). When Premium cannot be reached and the bundled
    // LanguageTool checks instead, DocumentChecker converts the text without it.
    const val PREMIUM_GERMAN_DUMMY_WORD = "KiloTango"

    private const val DUMMY_WORD = "Dummy"
    private const val VOWEL_DUMMY_WORD = "Ina"

    // The words that precede the number of a placeholder, by language prefix.
    private val SINGULAR_WORDS: Map<String, String> =
      mapOf(
        "fr" to "Jimmy-",
        "sv" to "Dummy-",
        "es" to "Maniquí-",
        "nl" to "Dummy+",
        "pl" to "Atrapa-",
      )
    private val PLURAL_WORDS: Map<String, String> =
      mapOf(
        "sv" to "Dumma-",
        "es" to "Maniquíes-",
        "nl" to "Dummy's+",
      )

    // Matches every placeholder that carries a number, in all languages. It is
    // built from the words above, so that it knows every word that generate()
    // can return.
    val NUMBERED_DUMMY_REGEX_STRING: String =
      (
        listOf(DUMMY_WORD, VOWEL_DUMMY_WORD, PREMIUM_GERMAN_DUMMY_WORD) +
          SINGULAR_WORDS.values +
          PLURAL_WORDS.values
      ).joinToString("|", "(?:", ")[0-9]+") { escapeForRegex(it) }
    val NUMBERED_DUMMY_REGEX = Regex(NUMBERED_DUMMY_REGEX_STRING)

    // Regex.escape() would quote the word as `\Q...\E`. The string above ends up
    // in `ltex.hiddenFalsePositives`, so it escapes each special character instead.
    private fun escapeForRegex(word: String): String =
      word.replace(Regex("""[\\^$.|?*+()\[\]{}]"""), """\\$0""")

    private val INSTANCE = DummyGenerator()
    private val INSTANCE_PLURAL = DummyGenerator(plural = true)
    private val INSTANCE_VOWEL = DummyGenerator(vowel = true)
    private val INSTANCE_PLURAL_VOWEL = DummyGenerator(plural = true, vowel = true)

    fun getInstance(
      plural: Boolean = false,
      vowel: Boolean = false,
    ): DummyGenerator =
      when {
        plural && !vowel -> INSTANCE_PLURAL
        !plural && vowel -> INSTANCE_VOWEL
        plural && vowel -> INSTANCE_PLURAL_VOWEL
        else -> INSTANCE
      }
  }
}
