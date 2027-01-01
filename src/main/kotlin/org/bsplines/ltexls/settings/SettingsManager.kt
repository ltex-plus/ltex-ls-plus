/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.settings

import org.bsplines.ltexls.languagetool.LanguageToolHttpInterface
import org.bsplines.ltexls.languagetool.LanguageToolInterface
import org.bsplines.ltexls.languagetool.LanguageToolJavaInterface
import org.bsplines.ltexls.languagetool.RuleIdPattern
import org.bsplines.ltexls.tools.I18n
import org.bsplines.ltexls.tools.Logging
import java.util.logging.Level

class SettingsManager(
  settings: Settings = Settings(),
  // Creates the backend for the bundled LanguageTool from the language, the
  // mother tongue and the size of the sentence cache. DocumentChecker passes a
  // function that creates it in a second process for the offline fallback.
  private val createBundledLanguageTool: (String, String, Long) -> LanguageToolInterface =
    ::LanguageToolJavaInterface,
) {
  private class CachedBackend(
    val settings: Settings,
    val backend: LanguageToolInterface?,
  )

  private val backends: MutableMap<String, CachedBackend> = HashMap()

  var settings: Settings = settings
    set(value) {
      field = value
      Logging.setLogLevel(value.logLevel)
    }

  init {
    Logging.setLogLevel(settings.logLevel)
  }

  // Startup defaults and settings used only for parsing or completion need no backend.
  val languageToolInterface: LanguageToolInterface?
    get() {
      val settings: Settings = this.settings
      val language: String = settings.languageShortCode
      val cached: CachedBackend? = this.backends[language]
      val differences: Set<SettingsDifference> =
        if (cached?.settings === settings) {
          emptySet()
        } else {
          settings.getDifferencesRelevantForLanguageTool(cached?.settings)
        }
      val backend: LanguageToolInterface? =
        if (differences.isEmpty()) {
          cached?.backend
        } else {
          if (Logging.LOGGER.isLoggable(Level.FINE)) {
            logDifferentSettings(language, differences)
          }
          reinitializeLanguageToolInterface()
        }

      if (cached?.settings !== settings) this.backends[language] = CachedBackend(settings, backend)
      backend?.allDisabledRules = settings.allDisabledRules
      backend?.allDictionaries = settings.allDictionaries
      backend?.languageToolOrgUsername = settings.languageToolOrgUsername
      backend?.languageToolOrgApiKey = settings.languageToolOrgApiKey
      return backend
    }

  private fun reinitializeLanguageToolInterface(): LanguageToolInterface? {
    val languageToolInterface: LanguageToolInterface =
      if (this.settings.languageToolHttpServerUri.isEmpty()) {
        this.createBundledLanguageTool(
          this.settings.languageShortCode,
          this.settings.motherTongueShortCode,
          this.settings.sentenceCacheSize,
        )
      } else {
        LanguageToolHttpInterface(
          this.settings.languageToolHttpServerUri,
          this.settings.languageShortCode,
          this.settings.motherTongueShortCode,
          this.settings.preferredVariants,
        )
      }

    if (!languageToolInterface.isInitialized()) return null

    if (this.settings.languageModelRulesDirectory.isNotEmpty()) {
      languageToolInterface.activateLanguageModelRules(this.settings.languageModelRulesDirectory)
    } else {
      if (this.settings.motherTongueShortCode.isNotEmpty()) {
        languageToolInterface.activateDefaultFalseFriendRules()
      }
    }

    languageToolInterface.enableRules(this.settings.enabledRules)
    languageToolInterface.disableRules(RuleIdPattern.selectRuleIds(this.settings.disabledRules))

    return languageToolInterface
  }

  companion object {
    fun logDifferentSettings(
      newLanguage: String,
      settingsDifferencesRelevantForLanguageTool: Set<SettingsDifference>,
    ) {
      val differences = HashSet<SettingsDifference>(settingsDifferencesRelevantForLanguageTool)
      val builder = StringBuilder()

      for (difference: SettingsDifference in differences) {
        if (builder.isNotEmpty()) builder.append("; ")
        builder.append("setting '")
        builder.append(difference.name)
        builder.append("', old '")
        builder.append(difference.otherValue)
        builder.append("', new '")
        builder.append(difference.thisValue)
        builder.append("'")
      }

      Logging.LOGGER.fine(
        I18n.format(
          "reinitializingLanguageToolDueToDifferentSettings",
          newLanguage,
          builder.toString(),
        ),
      )
    }
  }
}
