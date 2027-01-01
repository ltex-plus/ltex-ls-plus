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
import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.tools.I18n
import org.bsplines.ltexls.tools.Logging
import org.languagetool.rules.RuleMatch

// The bundled LanguageTool in a second process (LanguageToolChildProcess). The
// matches are the ones LanguageToolJavaInterface returns for the same text.
class LanguageToolChildProcessInterface(
  private val childProcess: LanguageToolChildProcess,
  languageShortCode: String,
  motherTongueShortCode: String,
  sentenceCacheSize: Long,
) : LanguageToolInterface() {
  private val backend: Int
  private val initialized: Boolean

  init {
    val request: JsonObject = createRequest("create")
    request.addProperty("language", languageShortCode)
    request.addProperty("motherTongue", motherTongueShortCode)
    request.addProperty("sentenceCacheSize", sentenceCacheSize)
    request.addProperty("logLevel", Logging.LOGGER.level.name)
    val response: JsonObject = this.childProcess.request(request)
    this.backend = response.get("backend").asInt
    this.initialized = response.get("initialized").asBoolean
  }

  override fun isInitialized(): Boolean = this.initialized

  override fun checkInternal(
    annotatedTextFragment: AnnotatedTextFragment,
  ): List<LanguageToolRuleMatch> {
    if (!this.initialized) {
      Logging.LOGGER.warning(I18n.format("skippingTextCheckAsLanguageToolHasNotBeenInitialized"))
      return emptyList()
    }

    annotatedTextFragment.document.raiseExceptionIfCanceled()
    val request: JsonObject = createBackendRequest("check")
    request.add(
      "annotation",
      LanguageToolHttpInterface.convertAnnotatedTextToJson(annotatedTextFragment.annotatedText),
    )
    request.addProperty(
      "enablePickyRules",
      annotatedTextFragment.codeFragment.settings.enablePickyRules,
    )
    request.addProperty("logLevel", Logging.LOGGER.level.name)
    val response: JsonObject = this.childProcess.request(request)
    annotatedTextFragment.document.raiseExceptionIfCanceled()

    return response.get("matches").asJsonArray.map { jsonElement: JsonElement ->
      val jsonMatch: JsonObject = jsonElement.asJsonObject
      LanguageToolRuleMatch.fromLanguageTool(
        getStringOrNull(jsonMatch, "ruleId"),
        getStringOrNull(jsonMatch, "sentence"),
        jsonMatch.get("fromPos").asInt,
        jsonMatch.get("toPos").asInt,
        jsonMatch.get("message").asString,
        jsonMatch.get("replacements").asJsonArray.map { it.asString },
        RuleMatch.Type.valueOf(jsonMatch.get("type").asString),
        annotatedTextFragment,
      )
    }
  }

  override fun activateDefaultFalseFriendRules() {
    this.childProcess.request(createBackendRequest("activateDefaultFalseFriendRules"))
  }

  override fun activateLanguageModelRules(languageModelRulesDirectory: String) {
    val request: JsonObject = createBackendRequest("activateLanguageModelRules")
    request.addProperty("directory", languageModelRulesDirectory)
    this.childProcess.request(request)
  }

  override fun enableRules(ruleIds: Set<String>) {
    this.childProcess.request(createBackendRequest("enableRules", ruleIds))
  }

  override fun disableRules(ruleIds: Set<String>) {
    this.childProcess.request(createBackendRequest("disableRules", ruleIds))
  }

  override fun enableEasterEgg() {
    this.childProcess.request(createBackendRequest("enableEasterEgg"))
  }

  private fun createRequest(method: String): JsonObject {
    val request = JsonObject()
    request.addProperty("method", method)
    return request
  }

  private fun createBackendRequest(
    method: String,
    ruleIds: Set<String>? = null,
  ): JsonObject {
    val request: JsonObject = createRequest(method)
    request.addProperty("backend", this.backend)

    if (ruleIds != null) {
      val jsonRuleIds = JsonArray()
      for (ruleId: String in ruleIds) jsonRuleIds.add(ruleId)
      request.add("ruleIds", jsonRuleIds)
    }

    return request
  }

  private fun getStringOrNull(
    jsonObject: JsonObject,
    key: String,
  ): String? {
    val jsonElement: JsonElement? = jsonObject.get(key)
    return if ((jsonElement == null) || jsonElement.isJsonNull) null else jsonElement.asString
  }
}
