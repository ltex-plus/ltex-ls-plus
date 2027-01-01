/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.bsplines.ltexls.server

import com.sun.net.httpserver.HttpServer
import org.bsplines.ltexls.languagetool.LanguageToolChildProcess
import org.bsplines.ltexls.languagetool.LanguageToolRuleMatch
import org.bsplines.ltexls.parsing.FragmentCache
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.settings.SettingsManager
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

// The offline fallback with a real second process. In the other tests, the
// DocumentChecker loads the bundled LanguageTool in the JVM of the tests.
class DocumentCheckerOfflineFallbackProcessTest {
  // The second process returns the matches that the bundled LanguageTool
  // returns in this process, for Markdown and LaTeX, with rules enabled and
  // disabled and with picky rules.
  @Test
  fun testMatchesEqualThoseOfThisProcess() {
    val started = ArrayList<LanguageToolChildProcess>()
    val settings: Settings =
      Settings(
        _languageShortCode = "en-US",
        _allEnabledRules = mapOf("en-US" to setOf("PASSIVE_VOICE")),
        _allDisabledRules = mapOf("en-US" to setOf("EN_A_VS_AN")),
        _enablePickyRules = true,
      )
    val fallbackSettings: Settings =
      settings.copy(
        _languageToolHttpServerUri = "http://127.0.0.1:${freePort()}",
        _languageToolHttpServerOfflineFallback = true,
      )
    val checker = createChecker(fallbackSettings, started)

    try {
      for ((languageId: String, code: String) in DOCUMENTS) {
        val expectedMatches: List<LanguageToolRuleMatch> =
          DocumentChecker(SettingsManager(settings)).check(createDocument(code, languageId)).first
        assertTrue(expectedMatches.size >= 2, expectedMatches.toString())
        assertEquals(
          expectedMatches.map { it.copy() },
          checker.check(createDocument(code, languageId)).first,
        )
      }

      assertEquals(1, started.size)
      assertTrue(checker.isOfflineFallbackProcessRunning)
    } finally {
      checker.stopOfflineFallbackProcess()
    }

    assertFalse(checker.isOfflineFallbackProcessRunning)
    assertFalse(started[0].isAlive())
  }

  // The process is stopped only after the HTTP server has answered again, and
  // the next fallback starts a new one.
  @Test
  fun testProcessStopsAfterServerAnswersAgain() {
    val started = ArrayList<LanguageToolChildProcess>()
    val port: Int = freePort()
    val checker =
      createChecker(
        Settings(
          _languageShortCode = "en-US",
          _languageToolHttpServerUri = "http://127.0.0.1:$port",
          _languageToolHttpServerOfflineFallback = true,
        ),
        started,
      )

    try {
      assertEquals(1, countUnknownWords(checker, "This is qwertyunknownone.\n"))
      assertTrue(checker.isOfflineFallbackProcessRunning)
      checker.stopOfflineFallbackProcessIfOnlineFor(0)
      assertTrue(checker.isOfflineFallbackProcessRunning)

      val server: HttpServer = startServer(port)

      try {
        assertEquals(0, countUnknownWords(checker, "This is qwertyunknowntwo.\n"))
      } finally {
        server.stop(0)
      }

      checker.stopOfflineFallbackProcessIfOnlineFor(TimeUnit.MINUTES.toMillis(5))
      assertTrue(checker.isOfflineFallbackProcessRunning)
      assertTrue(started[0].isAlive())
      checker.stopOfflineFallbackProcessIfOnlineFor(0)
      assertFalse(checker.isOfflineFallbackProcessRunning)
      assertFalse(started[0].isAlive())

      assertEquals(1, countUnknownWords(checker, "This is qwertyunknownthree.\n"))
      assertEquals(2, started.size)
      assertNotEquals(started[0].pid, started[1].pid)
      assertTrue(started[1].isAlive())
    } finally {
      checker.stopOfflineFallbackProcess()
    }
  }

  // A check that falls back before the delay has passed keeps the process.
  @Test
  fun testFallbackKeepsProcess() {
    val started = ArrayList<LanguageToolChildProcess>()
    val port: Int = freePort()
    val checker =
      createChecker(
        Settings(
          _languageShortCode = "en-US",
          _languageToolHttpServerUri = "http://127.0.0.1:$port",
          _languageToolHttpServerOfflineFallback = true,
        ),
        started,
      )

    try {
      assertEquals(1, countUnknownWords(checker, "This is qwertyunknownone.\n"))
      val server: HttpServer = startServer(port)

      try {
        assertEquals(0, countUnknownWords(checker, "This is qwertyunknowntwo.\n"))
      } finally {
        server.stop(0)
      }

      assertEquals(1, countUnknownWords(checker, "This is qwertyunknownthree.\n"))
      checker.stopOfflineFallbackProcessIfOnlineFor(0)
      assertTrue(checker.isOfflineFallbackProcessRunning)
      assertEquals(1, started.size)
    } finally {
      checker.stopOfflineFallbackProcess()
    }
  }

  // While the HTTP server cannot be reached, the process is stopped once no
  // check has used it for the given time, and the next check starts a new one.
  @Test
  fun testUnusedProcessStops() {
    val started = ArrayList<LanguageToolChildProcess>()
    val checker =
      createChecker(
        Settings(
          _languageShortCode = "en-US",
          _languageToolHttpServerUri = "http://127.0.0.1:${freePort()}",
          _languageToolHttpServerOfflineFallback = true,
        ),
        started,
      )

    try {
      checker.stopOfflineFallbackProcessIfUnusedFor(0)
      assertEquals(1, countUnknownWords(checker, "This is qwertyunknownone.\n"))
      checker.stopOfflineFallbackProcessIfUnusedFor(TimeUnit.MINUTES.toMillis(15))
      assertTrue(checker.isOfflineFallbackProcessRunning)
      checker.stopOfflineFallbackProcessIfUnusedFor(0)
      assertFalse(checker.isOfflineFallbackProcessRunning)
      assertFalse(started[0].isAlive())

      assertEquals(1, countUnknownWords(checker, "This is qwertyunknowntwo.\n"))
      assertEquals(2, started.size)
      assertTrue(started[1].isAlive())
    } finally {
      checker.stopOfflineFallbackProcess()
    }
  }

  // When the process cannot be started, or has been killed, the bundled
  // LanguageTool is loaded in this process.
  @Test
  fun testFailedProcessFallsBackToThisProcess() {
    val settings =
      Settings(
        _languageShortCode = "en-US",
        _languageToolHttpServerUri = "http://127.0.0.1:${freePort()}",
        _languageToolHttpServerOfflineFallback = true,
      )
    val notStarted =
      DocumentChecker(
        SettingsManager(settings),
        FragmentCache(),
        startOfflineFallbackProcess = {
          LanguageToolChildProcess.start(listOf("/nonexistent/java"))
        },
      )
    assertEquals(1, countUnknownWords(notStarted, "This is qwertyunknownone.\n"))
    assertFalse(notStarted.isOfflineFallbackProcessRunning)
    assertEquals(1, countUnknownWords(notStarted, "This is qwertyunknowntwo.\n"))

    val started = ArrayList<LanguageToolChildProcess>()
    val killed = createChecker(settings, started)

    try {
      assertEquals(1, countUnknownWords(killed, "This is qwertyunknownone.\n"))
      val processHandle: ProcessHandle = ProcessHandle.of(started[0].pid!!).get()
      processHandle.destroyForcibly()
      processHandle.onExit().get(EXIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)

      assertEquals(1, countUnknownWords(killed, "This is qwertyunknowntwo.\n"))
      assertFalse(killed.isOfflineFallbackProcessRunning)
      assertEquals(1, countUnknownWords(killed, "This is qwertyunknownthree.\n"))
      assertEquals(1, started.size)
    } finally {
      killed.stopOfflineFallbackProcess()
    }
  }

  companion object {
    private const val EMPTY_RESPONSE = """{"language":{"code":"en-US"},"matches":[]}"""
    private const val STATUS_CODE_SUCCESS = 200
    private const val EXIT_TIMEOUT_SECONDS = 10L
    private val DOCUMENTS: List<Pair<String, String>> =
      listOf(
        Pair(
          "markdown",
          "# A qwertyunknownone heading\n\nThis is an test. The ball was kicked by him, " +
            "and their is **many** thing to see.\n\nAn other paragraph with a error.\n",
        ),
        Pair(
          "latex",
          "\\section{A qwertyunknowntwo section}\n\nThis is \\textbf{an test}, and for " +
            "\$E = mc^2\$ their is many thing to see in Ref.~\\cite{x}.\n\n" +
            "The ball was kicked by him \\footnote{A footnote with a error.}.\n",
        ),
      )

    private fun createChecker(
      settings: Settings,
      started: MutableList<LanguageToolChildProcess>,
    ): DocumentChecker =
      DocumentChecker(
        SettingsManager(settings),
        FragmentCache(),
        startOfflineFallbackProcess = {
          LanguageToolChildProcess.start().also { started.add(it) }
        },
      )

    private fun countUnknownWords(
      checker: DocumentChecker,
      code: String,
    ): Int = checker.check(createDocument(code, "markdown")).first.count { it.isUnknownWordRule() }

    private fun createDocument(
      code: String,
      languageId: String,
    ): LtexTextDocumentItem =
      LtexTextDocumentItem(LtexLanguageServer(), "untitled:offline", languageId, 1, code)

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    // Answers every check with no matches.
    private fun startServer(port: Int): HttpServer {
      val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0)
      server.createContext("/v2/check") { exchange ->
        exchange.requestBody.readAllBytes()
        val body: ByteArray = EMPTY_RESPONSE.toByteArray()
        exchange.sendResponseHeaders(STATUS_CODE_SUCCESS, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
      }
      server.start()
      return server
    }
  }
}
