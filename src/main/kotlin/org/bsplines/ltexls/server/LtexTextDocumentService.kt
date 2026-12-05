/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.server

import org.bsplines.ltexls.languagetool.LanguageToolRuleMatch
import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.tools.I18n
import org.bsplines.ltexls.tools.Logging
import org.bsplines.ltexls.tools.Tools
import org.eclipse.lsp4j.CodeAction
import org.eclipse.lsp4j.CodeActionParams
import org.eclipse.lsp4j.Command
import org.eclipse.lsp4j.CompletionItem
import org.eclipse.lsp4j.CompletionList
import org.eclipse.lsp4j.CompletionParams
import org.eclipse.lsp4j.Diagnostic
import org.eclipse.lsp4j.DiagnosticSeverity
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.DidSaveTextDocumentParams
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.jsonrpc.CancelChecker
import org.eclipse.lsp4j.jsonrpc.CompletableFutures
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.TextDocumentService
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

@Suppress("TooManyFunctions")
class LtexTextDocumentService(
  val languageServer: LtexLanguageServer,
) : TextDocumentService {
  val documents: MutableMap<String, LtexTextDocumentItem> = HashMap()

  override fun completion(
    params: CompletionParams,
  ): CompletableFuture<Either<List<CompletionItem>, CompletionList>> {
    // Empty results are returned as `CompletionList(isIncomplete=false, items=[])` rather than a
    // bare `[]`. Per the LSP spec an empty array is already complete, but some clients (notably
    // outside VS Code) misread it as incomplete and keep re-requesting; the explicit object form
    // is unambiguous.
    return if (this.languageServer.settingsManager.settings.completionEnabled) {
      val uri: String =
        params.textDocument?.uri ?: return CompletableFuture.completedFuture(
          Either.forRight(CompletionList(emptyList())),
        )
      val document: LtexTextDocumentItem =
        getDocument(uri) ?: run {
          Logging.LOGGER.warning(I18n.format("couldNotFindDocumentWithUri", uri))
          return CompletableFuture.completedFuture(
            Either.forRight(CompletionList(emptyList())),
          )
        }

      CompletableFuture.completedFuture(
        Either.forRight(
          this.languageServer.completionListProvider.createCompletionList(
            document,
            params.position,
          ),
        ),
      )
    } else {
      CompletableFuture.completedFuture(Either.forRight(CompletionList(emptyList())))
    }
  }

  override fun didOpen(params: DidOpenTextDocumentParams) {
    val uri: String = params.textDocument.uri
    this.documents[uri] = LtexTextDocumentItem(this.languageServer, params.textDocument)
    val document: LtexTextDocumentItem = getDocument(uri) ?: return

    if (
      this.languageServer.settingsManager.settings.checkFrequency != Settings.CheckFrequency.Manual
    ) {
      this.languageServer.singleThreadExecutorService.execute {
        checkAndPublishDiagnostics(document)
      }
    }
  }

  override fun didClose(params: DidCloseTextDocumentParams) {
    val uri: String = params.textDocument.uri
    if (getDocument(uri) == null) return

    this.documents.remove(uri)
    this.languageServer.fragmentCache.removeByUri(uri)

    if (this.languageServer.settingsManager.settings.clearDiagnosticsWhenClosingFile) {
      languageServer.languageClient?.publishDiagnostics(PublishDiagnosticsParams(uri, emptyList()))
    }
  }

  override fun didSave(params: DidSaveTextDocumentParams) {
    if (
      this.languageServer.settingsManager.settings.checkFrequency != Settings.CheckFrequency.Save
    ) {
      return
    }

    val uri: String = params.textDocument.uri
    val document: LtexTextDocumentItem = getDocument(uri) ?: return
    if (document.beingChecked) document.cancelCheck()

    this.languageServer.singleThreadExecutorService.execute {
      checkAndPublishDiagnostics(document)
    }
  }

  override fun didChange(params: DidChangeTextDocumentParams) {
    val uri: String = params.textDocument.uri
    val document: LtexTextDocumentItem = getDocument(uri) ?: return
    if (document.beingChecked) document.cancelCheck()

    this.languageServer.singleThreadExecutorService.execute {
      document.applyTextChangeEvents(params.contentChanges)
      document.version = params.textDocument.version

      if (
        this.languageServer.settingsManager.settings.checkFrequency == Settings.CheckFrequency.Edit
      ) {
        checkAndPublishDiagnostics(document)
      }
    }
  }

  // Runs in a task on singleThreadExecutorService, whose execute() keeps an
  // exception that escapes the task in the task's future, where nothing reads
  // it. So every failure is caught here, except a cancellation, with which a
  // newer check replaces this one. A failure is logged and published as one
  // error diagnostic, the only report of it that a client shows: an empty list
  // would read as a document without findings, and publishing nothing leaves a
  // client that waits for diagnostics, such as ltex-cli-plus, waiting forever.
  @Suppress("TooGenericExceptionCaught")
  internal fun checkAndPublishDiagnostics(document: LtexTextDocumentItem) {
    var exception: Exception? = null

    try {
      document.checkAndPublishDiagnosticsWithoutCache()
      document.raiseExceptionIfCanceled()
    } catch (e: ExecutionException) {
      exception = e
    } catch (e: InterruptedException) {
      exception = e
    } catch (e: Throwable) {
      Tools.rethrowCancellationException(e)
      Logging.LOGGER.severe(I18n.format("couldNotCheckDocument", e, document.uri))
      publishCheckFailure(document, e)
    }

    if (exception != null) {
      Tools.rethrowCancellationException(exception)
      Logging.LOGGER.warning(I18n.format(exception))
    }
  }

  private fun publishCheckFailure(
    document: LtexTextDocumentItem,
    throwable: Throwable,
  ) {
    val diagnostic =
      Diagnostic(
        Range(Position(0, 0), Position(0, 0)),
        I18n.format("couldNotCheckThisDocument", throwable.toString()),
        DiagnosticSeverity.Error,
        CodeActionProvider.DIAGNOSTIC_SOURCE,
      )
    this.languageServer.languageClient?.publishDiagnostics(
      PublishDiagnosticsParams(document.uri, listOf(diagnostic)),
    )
  }

  @Suppress("TooGenericExceptionCaught")
  override fun codeAction(
    params: CodeActionParams,
  ): CompletableFuture<List<Either<Command, CodeAction>>> {
    if (params.context.diagnostics.isEmpty()) {
      return CompletableFuture.completedFuture(emptyList())
    }

    val uri: String = params.textDocument.uri
    val document: LtexTextDocumentItem =
      getDocument(uri) ?: run {
        Logging.LOGGER.warning(I18n.format("couldNotFindDocumentWithUri", uri))
        return CompletableFuture.completedFuture(emptyList())
      }

    return CompletableFutures.computeAsync(
      this.languageServer.singleThreadExecutorService,
    ) { lspCancelChecker: CancelChecker ->
      document.lspCancelChecker = lspCancelChecker

      try {
        val checkingResult: Pair<List<LanguageToolRuleMatch>, List<AnnotatedTextFragment>> =
          document.checkWithCache()
        val codeActions: List<Either<Command, CodeAction>> =
          this.languageServer.codeActionProvider.generate(params, document, checkingResult)
        document.raiseExceptionIfCanceled()
        codeActions
      } catch (e: ExecutionException) {
        Tools.rethrowCancellationException(e)
        Logging.LOGGER.warning(I18n.format(e))
        emptyList()
      } catch (e: InterruptedException) {
        Tools.rethrowCancellationException(e)
        Logging.LOGGER.warning(I18n.format(e))
        emptyList()
      } catch (e: Throwable) {
        // A check that fails is reported as an error diagnostic (see
        // checkAndPublishDiagnostics), and the code actions for that diagnostic
        // run the check again. An error response would stop a client that asks
        // for the code actions of each diagnostic before it shows it, such as
        // ltex-cli-plus, so the failure is logged and answered with none.
        Tools.rethrowCancellationException(e)
        Logging.LOGGER.severe(I18n.format("couldNotCheckDocument", e, uri))
        emptyList()
      }
    }
  }

  private fun getDocument(uri: String): LtexTextDocumentItem? =
    this.documents[uri] ?: run {
      Logging.LOGGER.warning(I18n.format("couldNotFindDocumentWithUri", uri))
      null
    }

  fun executeFunctionForEachDocument(function: (LtexTextDocumentItem) -> Unit) {
    this.documents.values.forEach(function)
  }
}
