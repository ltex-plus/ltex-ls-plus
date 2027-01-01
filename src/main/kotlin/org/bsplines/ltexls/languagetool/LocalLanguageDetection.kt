/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import org.languagetool.language.identifier.SimpleLanguageIdentifier

private val identifier: SimpleLanguageIdentifier by lazy {
  withLanguageToolStdoutSuppressed { SimpleLanguageIdentifier() }
}

internal fun detectLanguageShortCodeLocally(text: String): String? {
  val cleanText: String = identifier.cleanAndShortenText(text)
  return identifier
    .detectLanguage(cleanText, emptyList(), emptyList())
    ?.detectedLanguage
    ?.shortCodeWithCountryAndVariant
}
