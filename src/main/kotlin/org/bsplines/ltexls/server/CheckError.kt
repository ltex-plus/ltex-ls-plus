/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.server

import org.eclipse.lsp4j.Diagnostic
import org.eclipse.lsp4j.DiagnosticSeverity
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range

// An error that left a document, or a part of it, unchecked. With
// ltex.errorReporting set to "diagnostic", it is published as an error
// diagnostic at this position: at the start of the paragraph for a paragraph
// that is too long, else at the start of the document.
class CheckError(
  val message: String,
  val position: Position = Position(0, 0),
) {
  fun toDiagnostic(): Diagnostic =
    Diagnostic(
      Range(this.position, this.position),
      this.message,
      DiagnosticSeverity.Error,
      CodeActionProvider.DIAGNOSTIC_SOURCE,
    )
}
