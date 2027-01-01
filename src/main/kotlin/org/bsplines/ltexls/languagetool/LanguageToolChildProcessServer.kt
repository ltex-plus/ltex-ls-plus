/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.bsplines.ltexls.tools.Logging
import org.bsplines.ltexls.tools.UnusedHeap
import org.languagetool.markup.AnnotatedText
import org.languagetool.markup.AnnotatedTextBuilder
import org.languagetool.rules.RuleMatch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintStream
import java.io.Writer
import java.nio.charset.StandardCharsets
import java.util.logging.Level
import kotlin.system.exitProcess

// The side of the second process: checks with the bundled LanguageTool for the
// language server, which started this process because the LanguageTool HTTP
// server cannot be reached (ltex.languageToolHttpServerOfflineFallback). The
// language server stops the process once the HTTP server can be reached again,
// which returns the memory of the bundled LanguageTool to the operating system.
//
// A request is one line of JSON and is answered with one line of JSON. The
// requests are those of LanguageToolInterface; LanguageToolChildProcessInterface
// sends them.
class LanguageToolChildProcessServer {
  private val backends: MutableList<LanguageToolJavaInterface> = ArrayList()

  // Answers requests until the reader is at its end, which is the case when the
  // language server closed its side or no longer runs.
  fun run(
    reader: BufferedReader,
    writer: Writer,
  ) {
    while (true) {
      val line: String = reader.readLine() ?: return
      writer.write(answer(line).toString())
      writer.write("\n")
      writer.flush()
    }
  }

  @Suppress("TooGenericExceptionCaught")
  private fun answer(line: String): JsonObject =
    try {
      handle(JsonParser.parseString(line).asJsonObject)
    } catch (e: RuntimeException) {
      val response = JsonObject()
      response.addProperty("error", e.toString())
      response
    }

  private fun handle(request: JsonObject): JsonObject {
    val response = JsonObject()

    when (val method: String = request.get("method").asString) {
      "create" -> {
        setLogLevel(request)
        val backend =
          LanguageToolJavaInterface(
            request.get("language").asString,
            request.get("motherTongue").asString,
            request.get("sentenceCacheSize").asLong,
          )
        this.backends.add(backend)
        response.addProperty("backend", this.backends.size - 1)
        response.addProperty("initialized", backend.isInitialized())
      }

      "check" -> {
        setLogLevel(request)
        response.add("matches", check(request))
      }

      "activateDefaultFalseFriendRules" -> {
        getBackend(request).activateDefaultFalseFriendRules()
      }

      "activateLanguageModelRules" -> {
        getBackend(request).activateLanguageModelRules(request.get("directory").asString)
      }

      "enableRules" -> {
        getBackend(request).enableRules(getRuleIds(request))
      }

      "disableRules" -> {
        getBackend(request).disableRules(getRuleIds(request))
      }

      "enableEasterEgg" -> {
        getBackend(request).enableEasterEgg()
      }

      else -> {
        throw IllegalArgumentException("unknown method '$method'")
      }
    }

    return response
  }

  private fun getBackend(request: JsonObject): LanguageToolJavaInterface =
    this.backends[request.get("backend").asInt]

  private fun getRuleIds(request: JsonObject): Set<String> =
    request.get("ruleIds").asJsonArray.mapTo(LinkedHashSet()) { it.asString }

  private fun setLogLevel(request: JsonObject) {
    Logging.setLogLevel(Level.parse(request.get("logLevel").asString))
  }

  private fun check(request: JsonObject): JsonArray {
    val matches: List<RuleMatch> =
      getBackend(request).checkAnnotatedText(
        convertJsonToAnnotatedText(request.get("annotation").asJsonArray),
        request.get("enablePickyRules").asBoolean,
      ) {}
    val jsonMatches = JsonArray()

    for (match: RuleMatch in matches) {
      val jsonMatch = JsonObject()
      jsonMatch.addProperty("ruleId", match.rule?.id)
      jsonMatch.addProperty("sentence", match.sentence?.text)
      jsonMatch.addProperty("fromPos", match.fromPos)
      jsonMatch.addProperty("toPos", match.toPos)
      jsonMatch.addProperty("message", match.message)
      val jsonReplacements = JsonArray()
      for (replacement: String in match.suggestedReplacements) jsonReplacements.add(replacement)
      jsonMatch.add("replacements", jsonReplacements)
      jsonMatch.addProperty("type", match.type.name)
      jsonMatches.add(jsonMatch)
    }

    return jsonMatches
  }

  companion object {
    // The inverse of LanguageToolHttpInterface.convertAnnotatedTextToJson.
    internal fun convertJsonToAnnotatedText(jsonAnnotation: JsonArray): AnnotatedText {
      val builder = AnnotatedTextBuilder()

      for (jsonElement: JsonElement in jsonAnnotation) {
        val jsonPart: JsonObject = jsonElement.asJsonObject

        if (jsonPart.has("text")) {
          builder.addText(jsonPart.get("text").asString)
        } else if (jsonPart.has("interpretAs")) {
          builder.addMarkup(jsonPart.get("markup").asString, jsonPart.get("interpretAs").asString)
        } else {
          builder.addMarkup(jsonPart.get("markup").asString)
        }
      }

      return builder.build()
    }

    // Entry point of the second process. The answers go to the standard output,
    // so everything else that is printed, such as output of LanguageTool, is
    // sent to the standard error output, where the language server logs too.
    @JvmStatic
    fun main(arguments: Array<String>) {
      val output: PrintStream = System.out
      System.setOut(System.err)
      UnusedHeap.returnToOperatingSystem()
      LanguageToolChildProcessServer().run(
        BufferedReader(InputStreamReader(System.`in`, StandardCharsets.UTF_8)),
        OutputStreamWriter(output, StandardCharsets.UTF_8),
      )
      exitProcess(0)
    }
  }
}
