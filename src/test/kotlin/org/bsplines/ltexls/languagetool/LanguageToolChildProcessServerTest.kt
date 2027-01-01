/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.bsplines.ltexls.languagetool

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilder
import org.bsplines.ltexls.parsing.CodeFragment
import org.bsplines.ltexls.server.LtexLanguageServer
import org.bsplines.ltexls.server.LtexTextDocumentItem
import org.bsplines.ltexls.settings.Settings
import org.languagetool.markup.AnnotatedText
import java.io.BufferedReader
import java.io.PipedReader
import java.io.PipedWriter
import java.io.StringReader
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.Path
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Runs the side of the second process in the JVM of the tests, connected
// through strings or pipes. DocumentCheckerOfflineFallbackProcessTest starts
// real processes.
class LanguageToolChildProcessServerTest {
  @Test
  fun testCheck() {
    val responses: List<JsonObject> =
      answer(CREATE_EN_US, createCheckRequest("This is qwertyunknown.\n"))
    assertEquals(0, responses[0].get("backend").asInt)
    assertTrue(responses[0].get("initialized").asBoolean)

    val matches: JsonArray = responses[1].get("matches").asJsonArray
    assertEquals(1, matches.size())
    val match: JsonObject = matches[0].asJsonObject
    assertEquals("MORFOLOGIK_RULE_EN_US", match.get("ruleId").asString)
    assertEquals(8, match.get("fromPos").asInt)
    assertEquals(21, match.get("toPos").asInt)
    assertEquals("This is qwertyunknown.", match.get("sentence").asString.trim())
    assertTrue(match.get("message").asString.isNotEmpty())
    assertTrue(match.get("replacements").isJsonArray)
    assertTrue(match.get("type").asString.isNotEmpty())
  }

  @Test
  fun testRuleRequests() {
    val check: String = createCheckRequest("This is qwertyunknown. I hat it.\n")
    val responses: List<JsonObject> =
      answer(
        CREATE_EN_US,
        """{"method":"disableRules","backend":0,"ruleIds":["MORFOLOGIK_RULE_EN_US"]}""",
        check,
        """{"method":"enableRules","backend":0,"ruleIds":["MORFOLOGIK_RULE_EN_US"]}""",
        """{"method":"enableEasterEgg","backend":0}""",
        """{"method":"activateDefaultFalseFriendRules","backend":0}""",
        """{"method":"activateLanguageModelRules","backend":0,"directory":"/nonexistent"}""",
        check,
      )
    assertEquals(emptyList(), getRuleIds(responses[2]))
    assertEquals(listOf("MORFOLOGIK_RULE_EN_US", "bspline"), getRuleIds(responses[7]))
  }

  @Test
  fun testErrors() {
    val responses: List<JsonObject> =
      answer(
        """{"method":"create","language":"xx-XX","motherTongue":"","sentenceCacheSize":0,""" +
          """"logLevel":"FINE"}""",
        """{"method":"unknown"}""",
        "not JSON",
        createCheckRequest("This is qwertyunknown.\n"),
      )
    assertFalse(responses[0].get("initialized").asBoolean)
    assertTrue(responses[1].get("error").asString.contains("unknown method 'unknown'"))
    assertTrue(responses[2].has("error"))
    assertEquals(0, responses[3].get("matches").asJsonArray.size())
  }

  @Test
  fun testAnnotatedTextSurvivesConversion() {
    val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("latex")
    builder.addCode("This is \\textbf{bold}, \$E = mc^2\$ and a \\cite{x} citation.\n")
    val annotatedText: AnnotatedText = builder.build()
    val converted: AnnotatedText =
      LanguageToolChildProcessServer.convertJsonToAnnotatedText(
        LanguageToolHttpInterface.convertAnnotatedTextToJson(annotatedText).asJsonArray,
      )
    assertEquals(annotatedText.plainText, converted.plainText)
    assertEquals(annotatedText.textWithMarkup, converted.textWithMarkup)

    // A position that LanguageTool cannot map is null in both.
    for (pos: Int in 0..annotatedText.plainText.length) {
      assertEquals(
        runCatching { annotatedText.getOriginalTextPositionFor(pos, false) }.getOrNull(),
        runCatching { converted.getOriginalTextPositionFor(pos, false) }.getOrNull(),
        "position $pos",
      )
    }
  }

  // The language server's side against the server in a thread: the interface
  // returns the matches of LanguageToolJavaInterface, an error answer and a
  // closed connection raise LanguageToolChildProcessException.
  @Test
  fun testInterface() {
    val requestWriter = PipedWriter()
    val responseWriter = PipedWriter()
    val requestReader = BufferedReader(PipedReader(requestWriter))
    val responseReader = BufferedReader(PipedReader(responseWriter))
    val serverThread: Thread =
      thread { LanguageToolChildProcessServer().run(requestReader, responseWriter) }
    val childProcess = LanguageToolChildProcess(null, responseReader, requestWriter)
    assertTrue(childProcess.isAlive())
    assertEquals(null, childProcess.pid)

    val fragment: AnnotatedTextFragment =
      createFragment("This is qwertyunknown. An other sentence with a error.\n")
    val expectedMatches: List<LanguageToolRuleMatch> =
      LanguageToolJavaInterface("en-US", "", 0).check(fragment)
    assertTrue(expectedMatches.size >= 2, expectedMatches.toString())

    val childInterface = LanguageToolChildProcessInterface(childProcess, "en-US", "", 0)
    assertTrue(childInterface.isInitialized())
    childInterface.enableRules(setOf("MORFOLOGIK_RULE_EN_US"))
    childInterface.disableRules(emptySet())
    childInterface.activateDefaultFalseFriendRules()
    childInterface.activateLanguageModelRules("/nonexistent")
    assertEquals(expectedMatches, childInterface.check(fragment))

    childInterface.enableEasterEgg()
    assertTrue(childInterface.check(createFragment("I hat it.\n")).any { it.ruleId == "bspline" })

    val unknownLanguage = LanguageToolChildProcessInterface(childProcess, "xx-XX", "", 0)
    assertFalse(unknownLanguage.isInitialized())
    assertEquals(emptyList(), unknownLanguage.check(fragment))

    val unknownMethod = JsonObject()
    unknownMethod.addProperty("method", "unknown")
    assertFailsWith<LanguageToolChildProcessException> { childProcess.request(unknownMethod) }

    childProcess.stop()
    childProcess.stop()
    serverThread.join(JOIN_TIMEOUT_MILLISECONDS)
    assertFalse(serverThread.isAlive)
    assertFalse(childProcess.isAlive())
    assertFailsWith<LanguageToolChildProcessException> { childInterface.check(fragment) }
  }

  @Test
  fun testExitedProcess() {
    val exited = LanguageToolChildProcess(null, BufferedReader(StringReader("")), StringWriter())
    assertFailsWith<LanguageToolChildProcessException> { exited.request(JsonObject()) }

    val notJson =
      LanguageToolChildProcess(null, BufferedReader(StringReader("not JSON\n[]\n")), StringWriter())
    assertFailsWith<LanguageToolChildProcessException> { notJson.request(JsonObject()) }
    assertFailsWith<LanguageToolChildProcessException> { notJson.request(JsonObject()) }

    assertFailsWith<LanguageToolChildProcessException> {
      LanguageToolChildProcess.start(listOf("/nonexistent/java"))
    }
  }

  @Test
  fun testCommand() {
    val path: Path =
      LanguageToolChildProcess.createClassPathArgumentFile("C:\\Program Files\\a \"b\"\\lib.jar")
    assertEquals(
      "-cp\n\"C:\\\\Program Files\\\\a \\\"b\\\"\\\\lib.jar\"\n",
      Files.readString(path),
    )

    val command: List<String> = LanguageToolChildProcess.createCommand(path)
    assertEquals(LanguageToolChildProcessServer::class.java.name, command.last())
    assertEquals("@$path", command[command.size - 2])

    // The file is deleted after the first answer.
    val childProcess =
      LanguageToolChildProcess(null, BufferedReader(StringReader("{}\n")), StringWriter(), path)
    assertTrue(Files.exists(path))
    childProcess.request(JsonObject())
    assertFalse(Files.exists(path))
  }

  companion object {
    private const val JOIN_TIMEOUT_MILLISECONDS = 10_000L
    private const val CREATE_EN_US =
      """{"method":"create","language":"en-US","motherTongue":"","sentenceCacheSize":0,""" +
        """"logLevel":"FINE"}"""

    private fun answer(vararg requests: String): List<JsonObject> {
      val writer = StringWriter()
      LanguageToolChildProcessServer().run(
        BufferedReader(StringReader(requests.joinToString("\n", postfix = "\n"))),
        writer,
      )
      return writer
        .toString()
        .trim()
        .lines()
        .map { JsonParser.parseString(it).asJsonObject }
    }

    private fun createCheckRequest(text: String): String {
      val request = JsonObject()
      request.addProperty("method", "check")
      request.addProperty("backend", 0)
      request.addProperty("enablePickyRules", false)
      request.addProperty("logLevel", "FINE")
      val jsonPart = JsonObject()
      jsonPart.addProperty("text", text)
      val jsonAnnotation = JsonArray()
      jsonAnnotation.add(jsonPart)
      request.add("annotation", jsonAnnotation)
      return request.toString()
    }

    private fun getRuleIds(response: JsonObject): List<String> =
      response.get("matches").asJsonArray.map { it.asJsonObject.get("ruleId").asString }

    private fun createFragment(code: String): AnnotatedTextFragment {
      val settings = Settings(_languageShortCode = "en-US")
      val builder: CodeAnnotatedTextBuilder = CodeAnnotatedTextBuilder.create("markdown")
      builder.setSettings(settings)
      builder.addCode(code)
      val document =
        LtexTextDocumentItem(LtexLanguageServer(), "untitled:test.md", "markdown", 1, code)
      return AnnotatedTextFragment(
        builder.build(),
        CodeFragment("markdown", code, 0, settings),
        document,
      )
    }
  }
}
