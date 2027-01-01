/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.server

import com.sun.net.httpserver.HttpServer
import org.bsplines.ltexls.parsing.FragmentCache
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.settings.SettingsManager
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Each test starts a second JVM that creates the language server and checks one
// document, and reads from the class loading log of that JVM whether the bundled
// LanguageTool and the language identifier were loaded. The JVM of the tests
// cannot answer this, because other tests load both.
class LazyLanguageToolLoadingTest {
  @Test
  fun testHttpServerCheckDoesNotLoadBundledLanguageTool() {
    val log: String = runCheckInNewJvm(SCENARIO_HTTP_SERVER)
    assertFalse(log.contains(BUNDLED_LANGUAGETOOL_CLASS), "JLanguageTool was loaded")
    assertFalse(log.contains(LANGUAGE_IDENTIFIER_CLASS), "SimpleLanguageIdentifier was loaded")
  }

  // Shows that the class loading log reports the bundled LanguageTool when a
  // check does use it, and that the language identifier stays unloaded when
  // ltex.language is not "auto".
  @Test
  fun testBundledCheckLoadsBundledLanguageTool() {
    val log: String = runCheckInNewJvm(SCENARIO_BUNDLED)
    assertTrue(log.contains(BUNDLED_LANGUAGETOOL_CLASS), "JLanguageTool was not loaded")
    assertFalse(log.contains(LANGUAGE_IDENTIFIER_CLASS), "SimpleLanguageIdentifier was loaded")
  }

  companion object {
    private const val SCENARIO_HTTP_SERVER = "httpServer"
    private const val SCENARIO_BUNDLED = "bundled"
    private const val BUNDLED_LANGUAGETOOL_CLASS = "] org.languagetool.JLanguageTool source:"
    private const val LANGUAGE_IDENTIFIER_CLASS =
      "] org.languagetool.language.identifier.SimpleLanguageIdentifier source:"
    private const val EMPTY_RESPONSE = """{"language":{"code":"en-US"},"matches":[]}"""
    private const val CODE = "This is qwertyunknownone.\n"
    private const val TIMEOUT_SECONDS = 120L
    private const val STATUS_CODE_SUCCESS = 200
    private const val LOG_TAIL_LENGTH = 2000

    private fun runCheckInNewJvm(scenario: String): String {
      val logFile: Path = Files.createTempFile("ltex-class-loading-", ".log")

      try {
        val process: Process =
          ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-Xlog:class+load=info",
            "-cp",
            System.getProperty("java.class.path"),
            LazyLanguageToolLoadingTest::class.java.name,
            scenario,
          ).redirectErrorStream(true)
            .redirectOutput(logFile.toFile())
            .start()

        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
          process.destroyForcibly()
          throw AssertionError("The second JVM did not exit in $TIMEOUT_SECONDS s")
        }

        val log: String = Files.readString(logFile)
        assertEquals(0, process.exitValue(), log.takeLast(LOG_TAIL_LENGTH))
        return log
      } finally {
        Files.deleteIfExists(logFile)
      }
    }

    // Entry point of the second JVM. Exits with 0 when the check ran on the
    // backend that the scenario names.
    @JvmStatic
    fun main(arguments: Array<String>) {
      val succeeded: Boolean =
        when (arguments.single()) {
          SCENARIO_HTTP_SERVER -> checkWithHttpServer()
          else -> check(Settings(_languageShortCode = "en-US")) == 1
        }
      exitProcess(if (succeeded) 0 else 1)
    }

    // Returns true if the check sent exactly one request to the HTTP server.
    private fun checkWithHttpServer(): Boolean {
      val requestCount = AtomicInteger()
      val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
      server.createContext("/v2/check") { exchange ->
        requestCount.incrementAndGet()
        exchange.requestBody.readAllBytes()
        val body: ByteArray = EMPTY_RESPONSE.toByteArray()
        exchange.sendResponseHeaders(STATUS_CODE_SUCCESS, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
      }
      server.start()

      try {
        val settings =
          Settings(
            _languageShortCode = "en-US",
            _languageToolHttpServerUri = "http://127.0.0.1:${server.address.port}",
          )
        check(settings)
        return requestCount.get() == 1
      } finally {
        server.stop(0)
      }
    }

    // Creates the language server as the launcher does, checks one document and
    // returns the number of unknown words reported.
    private fun check(settings: Settings): Int {
      val document =
        LtexTextDocumentItem(LtexLanguageServer(), "untitled:test.md", "markdown", 1, CODE)
      val checker = DocumentChecker(SettingsManager(settings), FragmentCache())
      return checker.check(document).first.count { it.isUnknownWordRule() }
    }
  }
}
