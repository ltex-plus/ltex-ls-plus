/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.server

import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpServer
import org.bsplines.ltexls.client.MockLtexLanguageClient
import org.bsplines.ltexls.languagetool.LanguageToolHttpInterface
import org.bsplines.ltexls.parsing.FragmentCache
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.settings.SettingsManager
import org.eclipse.lsp4j.Diagnostic
import org.eclipse.lsp4j.DiagnosticSeverity
import org.eclipse.lsp4j.MessageType
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.TextDocumentContentChangeEvent
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

// What happens when the LanguageTool HTTP server answers a check with a status
// other than 200. A local server stands in for LanguageTool Premium and answers
// with the status and the body Premium sends.
class DocumentCheckerHttpServerRejectedTest {
  // The user is told why, and the bundled LanguageTool is not used, even with
  // ltex.languageToolHttpServerOfflineFallback on: the server was reached.
  @Test
  fun testRejectionIsShownAndNotFallenBackFrom() {
    val server = startServer(listOf(Pair(403, AUTH_EXCEPTION)))
    try {
      val messages = ArrayList<String>()
      val checker =
        DocumentChecker(
          SettingsManager(settings(server)),
          FragmentCache(),
          showErrorMessage = { messages.add(it) },
        )
      val (matches, _) = checker.check(createDocument(TEXT))

      assertEquals(emptyList(), matches)
      assertEquals(
        listOf(
          "The LanguageTool HTTP server '127.0.0.1:${server.address.port}' rejected the check " +
            "with HTTP status code 403: No user found for given username " +
            "'nobody@example.com' and given api key",
        ),
        messages,
      )
    } finally {
      server.stop(0)
    }
  }

  // Every rejected check is shown, not only the first.
  @Test
  fun testEveryRejectedCheckIsShown() {
    val server = startServer(listOf(Pair(403, AUTH_EXCEPTION)))
    try {
      val messages = ArrayList<String>()
      val checker =
        DocumentChecker(
          SettingsManager(settings(server)),
          FragmentCache(),
          showErrorMessage = { messages.add(it) },
        )
      checker.check(createDocument(TEXT))
      checker.check(createDocument(TEXT))
      assertEquals(2, messages.size)
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun testRejectionWithoutBody() {
    val server = startServer(listOf(Pair(500, "")))
    try {
      val messages = ArrayList<String>()
      val checker =
        DocumentChecker(
          SettingsManager(settings(server)),
          FragmentCache(),
          showErrorMessage = { messages.add(it) },
        )
      checker.check(createDocument(TEXT))
      assertEquals(
        listOf(
          "The LanguageTool HTTP server '127.0.0.1:${server.address.port}' rejected the check " +
            "with HTTP status code 500",
        ),
        messages,
      )
    } finally {
      server.stop(0)
    }
  }

  // A rejected check is not cached as a text without mistakes: once the server
  // accepts checks again, unchanged paragraphs are sent again and get their
  // underlines.
  @Test
  fun testRejectionIsNotCached() {
    val requestCount = AtomicInteger()
    val responses = listOf(Pair(429, "Too many requests"), Pair(200, ONE_MATCH))
    val server = startServer(responses, requestCount)
    try {
      val cache = FragmentCache()
      val checker = DocumentChecker(SettingsManager(settings(server)), cache)
      val text = "This is qwertyunknownone.\n\nThis is qwertyunknowntwo.\n"

      val (rejectedMatches, _) = checker.check(createDocument(text))
      assertEquals(emptyList(), rejectedMatches)
      assertEquals(0, cache.size)

      val (matches, _) = checker.check(createDocument(text))
      assertEquals(2, requestCount.get())
      assertEquals(1, matches.size)
    } finally {
      server.stop(0)
    }
  }

  // A paragraph checked on its own (not merged with its neighbours) is not
  // cached either.
  @Test
  fun testRejectionOfSingleParagraphIsNotCached() {
    val server = startServer(listOf(Pair(403, AUTH_EXCEPTION)))
    try {
      val cache = FragmentCache()
      val checker = DocumentChecker(SettingsManager(settings(server)), cache)
      checker.check(createDocument(TEXT))
      assertEquals(0, cache.size)
    } finally {
      server.stop(0)
    }
  }

  // After a rejection such as 403, which every other request of the check would
  // get too, the check stops: the other paragraphs are not sent, and the user
  // gets one message.
  @Test
  fun testRejectionStopsCheck() {
    val requestCount = AtomicInteger()
    val server = startServer(listOf(Pair(403, AUTH_EXCEPTION)), requestCount)
    try {
      val messages = ArrayList<String>()
      val checker =
        DocumentChecker(
          SettingsManager(settings(server, MAX_REQUEST_SIZE)),
          FragmentCache(),
          showErrorMessage = { messages.add(it) },
        )
      checker.check(createDocument(THREE_PARAGRAPHS))
      assertEquals(1, requestCount.get())
      assertEquals(1, messages.size)
    } finally {
      server.stop(0)
    }
  }

  // A request rejected as too long (413) affects only its paragraph: the message
  // names its lines, and the other paragraphs are checked.
  @Test
  fun testTooLongNamesLinesAndCheckGoesOn() {
    val requestCount = AtomicInteger()
    val server =
      startServer(requestCount) { _: Int, request: String ->
        if (request.contains("qwertytoolong")) {
          Pair(413, "Error: Your text exceeds the limit\n")
        } else {
          Pair(200, EMPTY_RESPONSE)
        }
      }
    try {
      val messages = ArrayList<String>()
      val checker =
        DocumentChecker(
          SettingsManager(settings(server, MAX_REQUEST_SIZE)),
          FragmentCache(),
          showErrorMessage = { messages.add(it) },
        )
      checker.check(createDocument(THREE_PARAGRAPHS))
      assertEquals(3, requestCount.get())
      assertEquals(
        listOf(
          "The LanguageTool HTTP server '127.0.0.1:${server.address.port}' rejected the check " +
            "with HTTP status code 413: Your text exceeds the limit (lines 3–4)",
        ),
        messages,
      )
    } finally {
      server.stop(0)
    }
  }

  // A paragraph rejected as too long is cached as one without mistakes: it would
  // be rejected again on every check. The next check sends nothing, and the
  // user gets no second message.
  @Test
  fun testTooLongParagraphIsCached() {
    val requestCount = AtomicInteger()
    val server =
      startServer(requestCount) { _: Int, request: String ->
        if (request.contains("qwertytoolong")) {
          Pair(413, "Error: Your text exceeds the limit\n")
        } else {
          Pair(200, EMPTY_RESPONSE)
        }
      }
    try {
      val messages = ArrayList<String>()
      val checker =
        DocumentChecker(
          SettingsManager(settings(server, MAX_REQUEST_SIZE)),
          FragmentCache(),
          showErrorMessage = { messages.add(it) },
        )
      checker.check(createDocument(THREE_PARAGRAPHS))
      checker.check(createDocument(THREE_PARAGRAPHS))
      assertEquals(3, requestCount.get())
      assertEquals(1, messages.size)
    } finally {
      server.stop(0)
    }
  }

  // Paragraphs merged into one request that is rejected as too long are not
  // cached: the length is that of the request, not of one paragraph.
  @Test
  fun testTooLongMergedRequestIsNotCached() {
    val requestCount = AtomicInteger()
    val responses = listOf(Pair(413, "Error: Your text exceeds the limit\n"))
    val server = startServer(responses, requestCount)
    try {
      val cache = FragmentCache()
      val messages = ArrayList<String>()
      val checker =
        DocumentChecker(
          SettingsManager(settings(server)),
          cache,
          showErrorMessage = { messages.add(it) },
        )
      checker.check(createDocument(THREE_PARAGRAPHS))
      assertEquals(0, cache.size)
      checker.check(createDocument(THREE_PARAGRAPHS))
      assertEquals(2, requestCount.get())
      assertEquals(2, messages.size)
    } finally {
      server.stop(0)
    }
  }

  // The server sends the rejection to the client as window/showMessage.
  @Test
  fun testServerSendsRejectionToClient() {
    val server = startServer(listOf(Pair(403, AUTH_EXCEPTION)))
    try {
      val languageServer = LtexLanguageServer()
      val languageClient = MockLtexLanguageClient()
      languageServer.connect(languageClient)
      languageServer.settingsManager.settings = settings(server)
      languageServer.documentChecker.check(
        LtexTextDocumentItem(languageServer, "untitled:rejected.md", "markdown", 1, TEXT),
      )

      val messageParams = languageClient.showMessageParamsList.single()
      assertEquals(MessageType.Error, messageParams.type)
      assertEquals(true, messageParams.message.contains("No user found"))
    } finally {
      server.stop(0)
    }
  }

  // With ltex.errorReporting set to "diagnostic", the rejection is published at
  // the start of the document, and no message is shown. The caret, which is there
  // after the edit, does not hold it back.
  @Test
  fun testRejectionIsPublishedAsDiagnostic() {
    val server = startServer(listOf(Pair(403, AUTH_EXCEPTION)))
    try {
      val languageServer = LtexLanguageServer()
      val languageClient = MockLtexLanguageClient(errorDiagnosticConfiguration(server))
      languageServer.connect(languageClient)
      val document = LtexTextDocumentItem(languageServer, "untitled:rejected.md", "markdown", 1, "")
      document.applyTextChangeEvent(
        TextDocumentContentChangeEvent(Range(Position(0, 0), Position(0, 0)), "a"),
      )
      document.caretPosition = Position(0, 0)
      document.checkAndPublishDiagnosticsWithoutCache()

      val diagnostic: Diagnostic =
        languageClient.publishDiagnosticsParamsList
          .single()
          .diagnostics
          .single()
      assertEquals(Range(Position(0, 0), Position(0, 0)), diagnostic.range)
      assertEquals(DiagnosticSeverity.Error, diagnostic.severity)
      assertEquals(true, diagnostic.message.left.contains("No user found"))
      assertEquals(emptyList(), languageClient.showMessageParamsList)
    } finally {
      server.stop(0)
    }
  }

  // A paragraph rejected as too long gets the diagnostic at its start, on every
  // check, although the second one takes the paragraph from the cache, and at
  // its new position when text is inserted above it. Once it is gone, so is the
  // diagnostic.
  @Test
  fun testTooLongIsPublishedAsDiagnosticOnEveryCheck() {
    val requestCount = AtomicInteger()
    val server =
      startServer(requestCount) { _: Int, request: String ->
        if (request.contains("qwertytoolong")) {
          Pair(413, "Error: Your text exceeds the limit\n")
        } else {
          Pair(200, EMPTY_RESPONSE)
        }
      }
    try {
      val languageServer = LtexLanguageServer()
      val configuration: JsonObject = errorDiagnosticConfiguration(server)
      configuration.addProperty("maxRequestSize", MAX_REQUEST_SIZE)
      val languageClient = MockLtexLanguageClient(configuration)
      languageServer.connect(languageClient)
      val document =
        LtexTextDocumentItem(
          languageServer,
          "untitled:rejected.md",
          "markdown",
          1,
          THREE_PARAGRAPHS,
        )

      document.checkAndPublishDiagnosticsWithoutCache()
      document.checkAndPublishDiagnosticsWithoutCache()
      assertEquals(3, requestCount.get())
      document.text = "A new first paragraph is here.\n\n$THREE_PARAGRAPHS"
      document.checkAndPublishDiagnosticsWithoutCache()
      assertEquals(4, requestCount.get())
      document.text = "The first paragraph is fine.\n"
      document.checkAndPublishDiagnosticsWithoutCache()

      val published: List<List<Pair<Position, String>>> =
        languageClient.publishDiagnosticsParamsList.map { params ->
          params.diagnostics.map { Pair(it.range.start, it.message.left.substringAfter("limit ")) }
        }
      assertEquals(
        listOf(
          listOf(Pair(Position(2, 0), "(lines 3–4)")),
          listOf(Pair(Position(2, 0), "(lines 3–4)")),
          listOf(Pair(Position(4, 0), "(lines 5–6)")),
          emptyList(),
        ),
        published,
      )
      assertEquals(emptyList(), languageClient.showMessageParamsList)
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun testRejectionReason() {
    assertEquals(
      "No user found for given username 'nobody@example.com' and given api key",
      LanguageToolHttpInterface.rejectionReason(AUTH_EXCEPTION),
    )
    assertEquals(
      "Too many requests",
      LanguageToolHttpInterface.rejectionReason("\n Too many requests \nmore"),
    )
    assertEquals("", LanguageToolHttpInterface.rejectionReason(" \n"))
    assertEquals(
      "",
      LanguageToolHttpInterface.rejectionReason("\n<!DOCTYPE html>\n<html><body>502 Bad Gateway"),
    )
    assertEquals("x".repeat(300) + "…", LanguageToolHttpInterface.rejectionReason("x".repeat(400)))
  }

  companion object {
    private const val AUTH_EXCEPTION =
      "Error: org.languagetool.server.AuthException: No user found for given username " +
        "'nobody@example.com' and given api key\n"
    private const val TEXT = "This is a sentence with a qwertyunknown word in it.\n"
    private const val ONE_MATCH = """{"language":{"code":"en-US"},"matches":[
      {"message":"Possible spelling mistake found.","shortMessage":"Spelling mistake",
       "replacements":[],"offset":8,"length":17,"sentence":"This is qwertyunknownone.",
       "rule":{"id":"MORFOLOGIK_RULE_EN_US","description":"Possible spelling mistake",
       "issueType":"misspelling","category":{"id":"TYPOS","name":"Possible Typo"}}}]}"""

    private const val EMPTY_RESPONSE = """{"language":{"code":"en-US"},"matches":[]}"""

    // Three paragraphs, the second over two lines. With a maxRequestSize of
    // MAX_REQUEST_SIZE, each is sent in a request of its own.
    private const val THREE_PARAGRAPHS =
      "The first paragraph is fine.\n\n" +
        "The second paragraph qwertytoolong\nspans two lines.\n\n" +
        "The third paragraph is fine.\n"
    private const val MAX_REQUEST_SIZE = 30

    private fun settings(
      server: HttpServer,
      maxRequestSize: Int? = null,
    ): Settings =
      Settings(
        _languageShortCode = "en-US",
        _languageToolHttpServerUri = "http://127.0.0.1:${server.address.port}",
        _languageToolHttpServerOfflineFallback = true,
        _maxRequestSize = maxRequestSize,
      )

    private fun errorDiagnosticConfiguration(server: HttpServer): JsonObject {
      val configuration = JsonObject()
      configuration.addProperty("errorReporting", "diagnostic")
      configuration.addProperty(
        "languageToolHttpServerUri",
        "http://127.0.0.1:${server.address.port}",
      )
      return configuration
    }

    private fun createDocument(code: String): LtexTextDocumentItem =
      LtexTextDocumentItem(LtexLanguageServer(), "untitled:rejected.md", "markdown", 1, code)

    // Answers the checks with the given statuses and bodies in turn, repeating
    // the last one.
    private fun startServer(
      responses: List<Pair<Int, String>>,
      requestCount: AtomicInteger = AtomicInteger(),
    ): HttpServer =
      startServer(requestCount) { index: Int, _: String ->
        responses[minOf(index, responses.size - 1)]
      }

    // Answers each check with the status and body that respond returns for the
    // number of the request, counted from 0, and its body.
    private fun startServer(
      requestCount: AtomicInteger,
      respond: (Int, String) -> Pair<Int, String>,
    ): HttpServer {
      val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
      server.createContext("/v2/check") { exchange ->
        val request: String = exchange.requestBody.readBytes().decodeToString()
        val (statusCode: Int, body: String) = respond(requestCount.getAndIncrement(), request)
        val bytes: ByteArray = body.toByteArray()
        exchange.sendResponseHeaders(statusCode, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
      }
      server.start()
      return server
    }
  }
}
