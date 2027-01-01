/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import java.io.OutputStream
import java.io.PrintStream

private val stdoutLock = Any()

// LanguageTool can print to stdout, which would corrupt the stdio LSP stream.
// See https://github.com/languagetool-org/languagetool/issues/3181
internal fun <T> withLanguageToolStdoutSuppressed(action: () -> T): T =
  synchronized(stdoutLock) {
    val stdout: PrintStream = System.out
    PrintStream(OutputStream.nullOutputStream()).use { sink ->
      System.setOut(sink)
      try {
        action()
      } finally {
        System.setOut(stdout)
      }
    }
  }
