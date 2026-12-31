/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import org.languagetool.language.identifier.SimpleLanguageIdentifier
import java.io.OutputStream
import java.io.PrintStream

private val identifier: SimpleLanguageIdentifier by lazy {
  // Some LanguageTool modules print to stdout during initialization, which corrupts stdio LSP.
  val stdout: PrintStream = System.out
  PrintStream(OutputStream.nullOutputStream()).use { sink ->
    System.setOut(sink)
    try {
      SimpleLanguageIdentifier()
    } finally {
      System.setOut(stdout)
    }
  }
}

internal fun detectLanguageShortCodeLocally(text: String): String? {
  val cleanText: String = identifier.cleanAndShortenText(text)
  return identifier
    .detectLanguage(cleanText, emptyList(), emptyList())
    ?.detectedLanguage
    ?.shortCodeWithCountryAndVariant
}
