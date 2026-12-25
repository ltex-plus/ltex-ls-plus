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
import org.bsplines.ltexls.languagetool.LanguageToolHttpServerUnreachableException
import org.bsplines.ltexls.parsing.FragmentCache
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.settings.SettingsManager
import org.eclipse.lsp4j.Position
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

// How the user is told that the LanguageTool HTTP server gave no answer: the
// laptop is offline, the server did not answer in time, or the connection broke.
// A local server stands in for LanguageTool. It does not answer in time for a
// text with "qwertyslow", and closes the connection for one with "qwertybroken".
class DocumentCheckerHttpServerUnansweredTest {
  private val requestCount = AtomicInteger()
  private val server: HttpServer = startServer()
  private val messages = ArrayList<String>()
  private val cache = FragmentCache()
  private var offline = false

  @AfterTest
  fun stopServer() {
    this.server.stop(0)
    (this.server.executor as java.util.concurrent.ExecutorService).shutdownNow()
  }

  // Shown once while the laptop is offline, with the advice to turn the fallback
  // on, and again after the server has answered in between.
  @Test
  fun testOfflineIsShownOnceUntilServerAnswers() {
    val checker = createChecker()
    this.offline = true
    checker.check(createDocument("First text.\n"))
    checker.check(createDocument("Second text.\n"))
    assertEquals(
      listOf(
        "Could not reach the LanguageTool HTTP server '127.0.0.1:${this.server.address.port}', " +
          "so new and changed text is not checked. To check it with the bundled LanguageTool " +
          "while the server cannot be reached, set " +
          "'ltex.languageToolHttpServerOfflineFallback' to true.",
      ),
      this.messages,
    )

    this.offline = false
    checker.check(createDocument("Second text.\n"))
    assertEquals(1, this.requestCount.get())
    this.offline = true
    checker.check(createDocument("Third text.\n"))
    assertEquals(2, this.messages.size)
  }

  // Two projects can use different servers: each server has its own message, and
  // an answer from one does not allow a second message for the other.
  @Test
  fun testMessageIsShownOncePerServer() {
    val checker = createChecker()
    val otherSettings: Settings =
      settings().copy(_languageToolHttpServerUri = "http://other-server.invalid")
    this.offline = true
    checker.check(createDocument("First text.\n"))
    checker.settingsManager.settings = otherSettings
    checker.check(createDocument("First text.\n"))
    assertEquals(2, this.messages.size)
    assertContains(this.messages[1], "'other-server.invalid'")

    this.offline = false
    checker.settingsManager.settings = settings()
    checker.check(createDocument("First text.\n"))
    this.offline = true
    checker.settingsManager.settings = otherSettings
    checker.check(createDocument("Second text.\n"))
    assertEquals(2, this.messages.size)
    checker.settingsManager.settings = settings()
    checker.check(createDocument("Second text.\n"))
    assertEquals(3, this.messages.size)
  }

  // A check that sends nothing, as all of its text is cached, says nothing about
  // the server: the message is not shown again after it.
  @Test
  fun testCheckFromCacheDoesNotAllowSecondMessage() {
    val checker = createChecker()
    checker.check(createDocument("First text.\n"))
    this.offline = true
    checker.check(createDocument("Second text.\n"))
    this.offline = false
    checker.check(createDocument("First text.\n"))
    assertEquals(1, this.requestCount.get())
    this.offline = true
    checker.check(createDocument("Second text.\n"))
    assertEquals(1, this.messages.size)
  }

  // Offline, a document whose text is all cached is checked completely, so there
  // is nothing to report.
  @Test
  fun testOfflineIsNotShownWhenAllTextIsCached() {
    val checker = createChecker()
    checker.check(createDocument("First text.\n"))
    this.offline = true
    checker.check(createDocument("First text.\n"))
    assertEquals(emptyList(), this.messages)
  }

  @Test
  fun testOfflineIsNotShownWithFallback() {
    val checker = createChecker(settings().copy(_languageToolHttpServerOfflineFallback = true))
    this.offline = true
    checker.check(createDocument("First text.\n"))
    assertEquals(emptyList(), this.messages)
  }

  // A text without an answer is not cached as one without mistakes: the next
  // check sends it again.
  @Test
  fun testTimeoutIsShownAndNotCached() {
    val checker = createChecker()
    checker.check(createDocument("This is qwertyslow.\n"))
    assertEquals(0, this.cache.size)
    checker.check(createDocument("This is qwertyslow.\n"))
    assertEquals(2, this.requestCount.get())
    assertContains(this.messages.single(), "did not answer within 1 s")
    assertContains(this.messages.single(), "ltex.languageToolHttpServerOfflineFallback")
  }

  // The fallback does not apply to a broken connection, so the message does not
  // advise it.
  @Test
  fun testBrokenConnectionIsShownAndNotCached() {
    val checker = createChecker()
    checker.check(createDocument("This is qwertybroken.\n"))
    assertEquals(0, this.cache.size)
    checker.check(createDocument("This is qwertybroken.\n"))
    assertEquals(2, this.requestCount.get())
    assertContains(this.messages.single(), "failed during the check")
    assertEquals(false, this.messages.single().contains("OfflineFallback"))
  }

  // Paragraphs merged into one request are not cached either.
  @Test
  fun testBrokenConnectionOfMergedParagraphsIsNotCached() {
    createChecker().check(createDocument("This is qwertybroken.\n\nThis is fine.\n"))
    assertEquals(1, this.requestCount.get())
    assertEquals(0, this.cache.size)
  }

  // While one paragraph gets no answer, the answers for the others do not make
  // the message appear on every check.
  @Test
  fun testPartlyAnsweredCheckDoesNotAllowSecondMessage() {
    val checker = createChecker(settings().copy(_maxRequestSize = 1))
    checker.check(createDocument("This is qwertybroken.\n\nFirst text.\n"))
    checker.check(createDocument("This is qwertybroken.\n\nSecond text.\n"))
    assertEquals(4, this.requestCount.get())
    assertEquals(1, this.messages.size)
  }

  // With ltex.errorReporting set to "diagnostic", every check with unchecked text
  // publishes one error, also when several requests got no answer.
  @Test
  fun testNoAnswerIsPublishedAsDiagnosticOnEveryCheck() {
    val configuration = JsonObject()
    configuration.addProperty("errorReporting", "diagnostic")
    configuration.addProperty("maxRequestSize", 1)
    configuration.addProperty("languageToolHttpServerUri", serverUri())
    val languageClient = MockLtexLanguageClient(configuration)
    val languageServer = LtexLanguageServer()
    languageServer.connect(languageClient)
    val text = "This is qwertybroken.\n\nThis is also qwertybroken.\n"
    val document = LtexTextDocumentItem(languageServer, "untitled:test.md", "markdown", 1, text)

    document.checkAndPublishDiagnosticsWithoutCache()
    document.checkAndPublishDiagnosticsWithoutCache()
    document.text = "This is fine.\n"
    document.checkAndPublishDiagnosticsWithoutCache()

    assertEquals(
      listOf(listOf(Position(0, 0)), listOf(Position(0, 0)), emptyList()),
      languageClient.publishDiagnosticsParamsList.map { params ->
        params.diagnostics.map { it.range.start }
      },
    )
    assertEquals(emptyList(), languageClient.showMessageParamsList)
  }

  private fun createChecker(settings: Settings = settings()): DocumentChecker =
    DocumentChecker(
      SettingsManager(settings),
      this.cache,
      findRouteFailure = {
        if (this.offline) {
          LanguageToolHttpServerUnreachableException(IOException("offline"))
        } else {
          null
        }
      },
      showErrorMessage = { this.messages.add(it) },
    )

  private fun settings(): Settings =
    Settings(
      _languageShortCode = "en-US",
      _languageToolHttpServerUri = serverUri(),
      _languageToolHttpServerTimeoutSeconds = 1,
    )

  private fun serverUri(): String = "http://127.0.0.1:${this.server.address.port}"

  private fun createDocument(code: String): LtexTextDocumentItem =
    LtexTextDocumentItem(LtexLanguageServer(), "untitled:test.md", "markdown", 1, code)

  private fun startServer(): HttpServer {
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.executor = Executors.newCachedThreadPool()
    server.createContext("/v2/check") { exchange ->
      val request: String = exchange.requestBody.readBytes().decodeToString()
      this.requestCount.incrementAndGet()

      if (request.contains("qwertybroken")) {
        exchange.close()
      } else {
        try {
          if (request.contains("qwertyslow")) Thread.sleep(SLOW_ANSWER_MILLISECONDS)
          val bytes: ByteArray = EMPTY_RESPONSE.toByteArray()
          exchange.sendResponseHeaders(200, bytes.size.toLong())
          exchange.responseBody.use { it.write(bytes) }
        } catch (ignored: InterruptedException) {
          // server stopped at the end of the test
        } catch (ignored: IOException) {
          // the client closed the connection after its timeout
        }
      }
    }
    server.start()
    return server
  }

  companion object {
    private const val EMPTY_RESPONSE = """{"language":{"code":"en-US"},"matches":[]}"""
    private const val SLOW_ANSWER_MILLISECONDS = 10_000L
  }
}
