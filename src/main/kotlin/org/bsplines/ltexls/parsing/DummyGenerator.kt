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

    if (languageToolPremium && !this.plural && lang.startsWith("de")) {
      return "$PREMIUM_GERMAN_DUMMY_WORD$number"
    }

    val pluralSuffixMap =
      mapOf(
        "sv" to "Dumma-$number",
        "es" to "Maniquíes-$number",
        "nl" to "Dummy's+$number",
        "de" to "Dummys",
      )

    val singularSuffixMap =
      mapOf(
        "fr" to "Jimmy-$number",
        "sv" to "Dummy-$number",
        "es" to "Maniquí-$number",
        "nl" to "Dummy+$number",
        "pl" to "Atrapa-$number",
      )

    if (this.plural) {
      for ((prefix, suffix) in pluralSuffixMap) {
        if (lang.startsWith(prefix)) return suffix
      }
      return "Dummies"
    }

    for ((prefix, suffix) in singularSuffixMap) {
      if (lang.startsWith(prefix)) return suffix
    }

    if (vowel || this.vowel) return "Ina$number"
    return "Dummy$number"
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

    // Matches every placeholder that carries a number, in all languages.
    const val NUMBERED_DUMMY_REGEX_STRING =
      "(?:Dummy|Ina|KiloTango|Jimmy-|Dummy-|Maniquí-|Maniquíes-|Atrapa-|Dummy\\+|Dummy's\\+)[0-9]+"
    val NUMBERED_DUMMY_REGEX = Regex(NUMBERED_DUMMY_REGEX_STRING)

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
