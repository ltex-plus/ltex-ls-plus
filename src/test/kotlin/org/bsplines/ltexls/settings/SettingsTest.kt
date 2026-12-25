/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.settings

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.eclipse.lsp4j.DiagnosticSeverity
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.logging.Level
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsTest {
  @Test
  fun testIsLanguageToolPremium() {
    fun isPremium(
      uri: String,
      username: String = "user",
      apiKey: String = "key",
    ): Boolean =
      Settings(
        _languageToolHttpServerUri = uri,
        _languageToolOrgUsername = username,
        _languageToolOrgApiKey = apiKey,
      ).isLanguageToolPremium

    assertTrue(isPremium("https://api.languagetoolplus.com"))
    assertTrue(isPremium("https://API.languagetoolplus.com/v2"))
    // Without credentials, the Premium endpoint checks like the free one.
    assertFalse(isPremium("https://api.languagetoolplus.com", apiKey = ""))
    assertFalse(isPremium("https://api.languagetoolplus.com", username = ""))
    // The free server, a self-hosted one, and the bundled LanguageTool (no URI,
    // as in the offline fallback).
    assertFalse(isPremium("https://api.languagetool.org"))
    assertFalse(isPremium("http://localhost:8081"))
    assertFalse(isPremium(""))
    assertFalse(isPremium("not a uri"))
  }

  // ltex.labels.disabledRules replaces the default for the languages it lists.
  // It is read from the ordinary settings: the workspace-specific settings that
  // VS Code sends hold only dictionary, disabledRules, enabledRules and
  // hiddenFalsePositives.
  @Test
  fun testLabelsDisabledRules() {
    val germanRules = JsonArray()
    germanRules.add("QB_NEW_*_PUNCTUATION_*")
    val byLanguage = JsonObject()
    byLanguage.add("de-DE", germanRules)
    val labels = JsonObject()
    labels.add("disabledRules", byLanguage)
    val jsonSettings = JsonObject()
    jsonSettings.add("labels", labels)

    val jsonWorkspaceSpecificSettings = JsonObject()
    jsonWorkspaceSpecificSettings.add("disabledRules", JsonObject())

    val settings: Settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(
      setOf("QB_NEW_*_PUNCTUATION_*"),
      settings.copy(_languageShortCode = "de-DE").labelsDisabledRules,
    )
    assertEquals(Settings.DEFAULT_LABELS_DISABLED_RULES, settings.labelsDisabledRules)
  }

  @Test
  fun testExpandExternalDictionaryFiles() {
    val dictionaryFile: File = File.createTempFile("ltex-dict-", ".txt")
    dictionaryFile.writeText("alpha\nbeta\n\n")

    try {
      val entries = JsonArray()
      entries.add(":" + dictionaryFile.absolutePath)
      val dictionary = JsonObject()
      dictionary.add("en-US", entries)
      val jsonSettings = JsonObject()
      jsonSettings.add("dictionary", dictionary)

      // Expansion on: the external file's lines become dictionary words, the ":"
      // marker is dropped, and the resolved file path is recorded for write-back.
      val expanded = Settings.fromJson(jsonSettings, null, true)
      assertTrue(expanded.dictionary.contains("alpha"))
      assertTrue(expanded.dictionary.contains("beta"))
      assertFalse(expanded.dictionary.contains(":" + dictionaryFile.absolutePath))
      assertEquals(
        listOf(dictionaryFile.absolutePath),
        expanded.externalSettingFiles("dictionary", "en-US"),
      )

      // Expansion off (default / editor-managed): raw ":" entry passes through
      // verbatim and no external file is recorded.
      val notExpanded = Settings.fromJson(jsonSettings, null, false)
      assertFalse(notExpanded.dictionary.contains("alpha"))
      assertTrue(notExpanded.dictionary.contains(":" + dictionaryFile.absolutePath))
      assertEquals(emptyList(), notExpanded.externalSettingFiles("dictionary", "en-US"))
    } finally {
      dictionaryFile.delete()
    }
  }

  @Test
  fun testWorkspaceFolderVariableInExternalFile() {
    val workspaceFolder: Path = Files.createTempDirectory("ltex-workspace-")

    try {
      val filePath = "$WORKSPACE_FOLDER/.ltex/dictionary.txt"
      Files.createDirectory(workspaceFolder.resolve(".ltex"))
      Files.writeString(workspaceFolder.resolve(".ltex/dictionary.txt"), "qwertyworkspaceword\n")

      val entries = JsonArray()
      entries.add(":$filePath")
      entries.add("inlineword")
      val dictionary = JsonObject()
      dictionary.add("en-US", entries)
      val jsonSettings = JsonObject()
      jsonSettings.add("dictionary", dictionary)

      // The file is read from the document's workspace folder, and recorded as
      // listed, so that the quick fix resolves it the same way to write it.
      val resolved = Settings.fromJson(jsonSettings, null, true, workspaceFolder)
      assertEquals(setOf("qwertyworkspaceword", "inlineword"), resolved.dictionary)
      assertEquals(listOf(filePath), resolved.externalSettingFiles("dictionary", "en-US"))

      // Without a workspace folder that contains the document, the file is
      // skipped, and the rest of the setting still applies.
      val unresolved = Settings.fromJson(jsonSettings, null, true)
      assertEquals(setOf("inlineword"), unresolved.dictionary)
      assertEquals(listOf(filePath), unresolved.externalSettingFiles("dictionary", "en-US"))
    } finally {
      workspaceFolder.toFile().deleteRecursively()
    }
  }

  // The quick fixes write to the first file listed that resolves for the
  // document: the project's file for a document in a workspace folder, the next
  // file for a document outside every folder.
  @Test
  fun testQuickFixFileIsTheFirstThatResolves() {
    val workspaceFolder: Path = Files.createTempDirectory("ltex-workspace-")
    val globalFile: File = File.createTempFile("ltex-dict-", ".txt")

    try {
      val entries = JsonArray()
      entries.add(":$WORKSPACE_FOLDER/.ltex/dictionary.txt")
      entries.add(":" + globalFile.absolutePath)
      val dictionary = JsonObject()
      dictionary.add("en-US", entries)
      val jsonSettings = JsonObject()
      jsonSettings.add("dictionary", dictionary)
      val settings = Settings.fromJson(jsonSettings, null, true)

      assertEquals(
        workspaceFolder.resolve(".ltex").resolve("dictionary.txt"),
        settings.resolveExternalSettingFile("dictionary", "en-US", workspaceFolder),
      )
      assertEquals(
        globalFile.toPath(),
        settings.resolveExternalSettingFile("dictionary", "en-US", null),
      )

      // With only the workspace folder's file listed, a document outside every
      // folder has no file to write to.
      val onlyWorkspaceFolderFile = JsonArray()
      onlyWorkspaceFolderFile.add(":$WORKSPACE_FOLDER/.ltex/dictionary.txt")
      dictionary.add("en-US", onlyWorkspaceFolderFile)
      assertNull(
        Settings
          .fromJson(jsonSettings, null, true)
          .resolveExternalSettingFile("dictionary", "en-US", null),
      )
    } finally {
      globalFile.delete()
      Files.delete(workspaceFolder)
    }
  }

  @Test
  fun testErrorReporting() {
    val jsonSettings = JsonObject()
    assertEquals(
      Settings.ErrorReporting.Message,
      Settings.fromJson(jsonSettings, null).errorReporting,
    )
    jsonSettings.addProperty("errorReporting", "diagnostic")
    assertEquals(
      Settings.ErrorReporting.Diagnostic,
      Settings.fromJson(jsonSettings, null).errorReporting,
    )
  }

  // ltex.dollarMath maps language IDs to booleans; a language it does not list
  // keeps dollar math.
  @Test
  fun testDollarMath() {
    val dollarMath = JsonObject()
    dollarMath.addProperty("mdx", false)
    dollarMath.addProperty("org", true)
    val jsonSettings = JsonObject()
    jsonSettings.add("dollarMath", dollarMath)
    val settings = Settings.fromJson(jsonSettings)

    assertFalse(settings.isDollarMathEnabled("mdx"))
    assertTrue(settings.isDollarMathEnabled("org"))
    assertTrue(settings.isDollarMathEnabled("markdown"))
    assertTrue(Settings().isDollarMathEnabled("mdx"))
  }

  @Test
  fun testResolveExternalFilePath() {
    val workspaceFolder: Path = Files.createTempDirectory("ltex-workspace-")
    val absoluteFile: File = File.createTempFile("ltex-dict-", ".txt")

    try {
      // "${workspaceFolder}" is the workspace folder that contains the document,
      // followed by "/" on every platform, or by "\" on Windows.
      val fileInFolder: Path = workspaceFolder.resolve("sub").resolve("dictionary.txt")
      assertEquals(
        fileInFolder,
        Settings.resolveExternalFilePath("$WORKSPACE_FOLDER/sub/dictionary.txt", workspaceFolder),
      )
      if (File.separatorChar == '\\') {
        assertEquals(
          fileInFolder,
          Settings.resolveExternalFilePath(
            "$WORKSPACE_FOLDER\\sub\\dictionary.txt",
            workspaceFolder,
          ),
        )
      }
      assertEquals(
        workspaceFolder,
        Settings.resolveExternalFilePath(WORKSPACE_FOLDER, workspaceFolder),
      )

      // Without such a folder, the path names no file.
      assertNull(Settings.resolveExternalFilePath("$WORKSPACE_FOLDER/sub/dictionary.txt", null))

      // The variable counts only as a whole path component.
      assertEquals(
        Paths.get("${WORKSPACE_FOLDER}x", "dictionary.txt"),
        Settings.resolveExternalFilePath("${WORKSPACE_FOLDER}x/dictionary.txt", workspaceFolder),
      )

      // A relative path stays relative to the server's working directory, with or
      // without a workspace folder, as before.
      assertEquals(
        Paths.get("sub", "dictionary.txt"),
        Settings.resolveExternalFilePath("sub/dictionary.txt", workspaceFolder),
      )
      assertEquals(
        Paths.get("sub", "dictionary.txt"),
        Settings.resolveExternalFilePath("sub/dictionary.txt", null),
      )

      // An absolute path (with a drive letter on Windows) is kept as it is.
      assertEquals(
        absoluteFile.toPath(),
        Settings.resolveExternalFilePath(absoluteFile.absolutePath, workspaceFolder),
      )

      // "~" is the home directory, with or without a workspace folder.
      val homeFile: Path = Paths.get(System.getProperty("user.home"), "dictionary.txt")
      assertEquals(homeFile, Settings.resolveExternalFilePath("~/dictionary.txt", workspaceFolder))
      assertEquals(homeFile, Settings.resolveExternalFilePath("~/dictionary.txt", null))
    } finally {
      absoluteFile.delete()
      Files.delete(workspaceFolder)
    }
  }

  @Test
  fun testExpandExternalHiddenFalsePositivesFileSkipsMalformed() {
    val file: File = File.createTempFile("ltex-fp-", ".txt")
    file.writeText(
      "{\"rule\":\"R1\",\"sentence\":\"^A\$\"}\nnot-json\n{\"rule\":\"R2\",\"sentence\":\"^B\$\"}\n",
    )

    try {
      val entries = JsonArray()
      entries.add(":" + file.absolutePath)
      val hiddenFalsePositives = JsonObject()
      hiddenFalsePositives.add("en-US", entries)
      val jsonSettings = JsonObject()
      jsonSettings.add("hiddenFalsePositives", hiddenFalsePositives)

      // One JSON object per line; the malformed middle line is skipped (not thrown).
      val expanded = Settings.fromJson(jsonSettings, null, true)
      assertEquals(2, expanded.hiddenFalsePositives.size)
      assertEquals(
        listOf(file.absolutePath),
        expanded.externalSettingFiles("hiddenFalsePositives", "en-US"),
      )
    } finally {
      file.delete()
    }
  }

  @Test
  fun testRemovalPrefixInteractsWithExternalDictionaryFile() {
    val dictionaryFile: File = File.createTempFile("ltex-dict-", ".txt")
    // A file line may itself use the "-" removal convention: "-beta" cancels the
    // "beta" contributed earlier by the same file.
    dictionaryFile.writeText("alpha\nbeta\n-beta\ndelta\n")

    try {
      // Folded in order: the file expands first (alpha, beta, -beta -> beta gone,
      // delta); then the inline "-alpha" cancels the file's alpha; then "gamma" adds.
      val entries = JsonArray()
      entries.add(":" + dictionaryFile.absolutePath)
      entries.add("-alpha")
      entries.add("gamma")
      val dictionary = JsonObject()
      dictionary.add("en-US", entries)
      val jsonSettings = JsonObject()
      jsonSettings.add("dictionary", dictionary)

      val expanded = Settings.fromJson(jsonSettings, null, true)
      assertEquals(setOf("delta", "gamma"), expanded.dictionary)
    } finally {
      dictionaryFile.delete()
    }
  }

  @Test
  fun testRemovalPrefixCancelsExternalHiddenFalsePositive() {
    val file: File = File.createTempFile("ltex-fp-", ".txt")
    val r1 = "{\"rule\":\"R1\",\"sentence\":\"^A\$\"}"
    val r2 = "{\"rule\":\"R2\",\"sentence\":\"^B\$\"}"
    file.writeText("$r1\n$r2\n")

    try {
      // Inline "-{...R1...}" cancels the R1 entry supplied by the file, leaving R2.
      val entries = JsonArray()
      entries.add(":" + file.absolutePath)
      entries.add("-$r1")
      val hiddenFalsePositives = JsonObject()
      hiddenFalsePositives.add("en-US", entries)
      val jsonSettings = JsonObject()
      jsonSettings.add("hiddenFalsePositives", hiddenFalsePositives)

      val expanded = Settings.fromJson(jsonSettings, null, true)
      assertEquals(1, expanded.hiddenFalsePositives.size)
      assertTrue(expanded.hiddenFalsePositives.any { it.ruleId == "R2" })
    } finally {
      file.delete()
    }
  }

  @Test
  @Suppress("LongMethod")
  fun testProperties() {
    var settings = Settings()
    var settings2 = Settings()

    settings = settings.copy(_enabled = setOf("markdown"))
    assertEquals(setOf("markdown"), settings.enabled)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_languageShortCode = "languageShortCode")
    assertEquals("languageShortCode", settings.languageShortCode)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_allDictionaries = settings.getModifiedDictionary(setOf("dictionary")))
    assertEquals(setOf("dictionary"), settings.dictionary)
    settings2 = compareSettings(settings, settings2, false)

    settings =
      settings.copy(
        _allDisabledRules = settings.getModifiedDisabledRules(setOf("disabledRules")),
      )
    assertEquals(setOf("disabledRules"), settings.disabledRules)
    settings2 = compareSettings(settings, settings2, true)

    settings =
      settings.copy(
        _allEnabledRules = settings.getModifiedEnabledRules(setOf("enabledRules")),
      )
    assertEquals(setOf("enabledRules"), settings.enabledRules)
    settings2 = compareSettings(settings, settings2, true)

    settings =
      settings.copy(
        _allHiddenFalsePositives =
          settings.getModifiedHiddenFalsePositives(
            setOf(HiddenFalsePositive("ruleId", "sentenceString")),
          ),
      )
    assertEquals(
      setOf(HiddenFalsePositive("ruleId", "sentenceString")),
      settings.hiddenFalsePositives,
    )
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_bibtexFields = mapOf(Pair("bibtexField", false)))
    assertEquals(mapOf(Pair("bibtexField", false)), settings.bibtexFields)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_latexCommands = mapOf(Pair("latexCommand", "ignore")))
    assertEquals(mapOf(Pair("latexCommand", "ignore")), settings.latexCommands)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_latexEnvironments = mapOf(Pair("latexEnvironment", "ignore")))
    assertEquals(mapOf(Pair("latexEnvironment", "ignore")), settings.latexEnvironments)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_markdownNodes = mapOf(Pair("markdownNode", "ignore")))
    assertEquals(mapOf(Pair("markdownNode", "ignore")), settings.markdownNodes)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_enablePickyRules = true)
    assertEquals(true, settings.enablePickyRules)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_motherTongueShortCode = "motherTongueShortCode")
    assertEquals("motherTongueShortCode", settings.motherTongueShortCode)
    settings2 = compareSettings(settings, settings2, true)

    // User entries merge with DEFAULT_PREFERRED_VARIANTS keyed by base language
    // (last-wins per base). The user-provided en-GB and de-AT override en-US and de-DE
    // respectively; pt-BR is not overridden so it is preserved.
    settings = settings.copy(_preferredVariants = listOf("en-GB", "de-AT"))
    assertEquals(listOf("en-GB", "de-AT", "pt-BR"), settings.preferredVariants)
    settings2 = compareSettings(settings, settings2, true)

    settings = settings.copy(_languageModelRulesDirectory = "languageModelRulesDirectory")
    assertEquals(
      "languageModelRulesDirectory",
      settings.languageModelRulesDirectory,
    )
    settings2 = compareSettings(settings, settings2, true)

    settings = settings.copy(_languageToolHttpServerUri = "languageToolHttpServerUri")
    assertEquals("languageToolHttpServerUri", settings.languageToolHttpServerUri)
    settings2 = compareSettings(settings, settings2, true)

    settings = settings.copy(_languageToolOrgUsername = "languageToolOrgUsername")
    assertEquals("languageToolOrgUsername", settings.languageToolOrgUsername)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_languageToolOrgApiKey = "languageToolOrgApiKey")
    assertEquals("languageToolOrgApiKey", settings.languageToolOrgApiKey)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_logLevel = Level.FINEST)
    assertEquals(Level.FINEST, settings.logLevel)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_sentenceCacheSize = 1337)
    assertEquals(1337, settings.sentenceCacheSize)
    settings2 = compareSettings(settings, settings2, true)

    settings = settings.copy(_diagnosticSeverity = mapOf(Pair("ruleId", DiagnosticSeverity.Error)))
    assertEquals(mapOf(Pair("ruleId", DiagnosticSeverity.Error)), settings.diagnosticSeverity)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_checkFrequency = Settings.CheckFrequency.Manual)
    assertEquals(Settings.CheckFrequency.Manual, settings.checkFrequency)
    settings2 = compareSettings(settings, settings2, false)

    settings = settings.copy(_clearDiagnosticsWhenClosingFile = false)
    assertEquals(false, settings.clearDiagnosticsWhenClosingFile)
    settings2 = compareSettings(settings, settings2, false)

    assertEquals(30L, Settings().paragraphCacheTtlMinutes)
    settings = settings.copy(_paragraphCacheTtlMinutes = 1234L)
    assertEquals(1234L, settings.paragraphCacheTtlMinutes)
    @Suppress("UNUSED_VALUE")
    settings2 = compareSettings(settings, settings2, false)
  }

  @Test
  fun testTildeExpansion() {
    var settings = Settings()
    val originalDirPath = "~/tildeExpansion"
    settings = settings.copy(_languageModelRulesDirectory = originalDirPath)
    val expandedDirPath = settings.languageModelRulesDirectory
    assertTrue(expandedDirPath.endsWith("tildeExpansion"))
    assertNotEquals(originalDirPath, expandedDirPath)
  }

  @Test
  fun testResolveEnvironmentVariableReference() {
    // Pick an environment variable that is actually set and whose name matches
    // the reference grammar, so the test does not depend on a hard-coded name.
    val setEntry: Map.Entry<String, String>? =
      System.getenv().entries.firstOrNull {
        Regex("""^[A-Za-z_][A-Za-z0-9_]*$""").matches(it.key) && it.value.isNotEmpty()
      }
    assertNotNull(setEntry, "expected at least one usable environment variable")
    val name: String = setEntry.key

    // Whole-value reference resolves to the variable's value, in both getters.
    var settings = Settings().copy(_languageToolOrgApiKey = "\${$name}")
    assertEquals(setEntry.value, settings.languageToolOrgApiKey)
    settings = Settings().copy(_languageToolOrgUsername = "\${$name}")
    assertEquals(setEntry.value, settings.languageToolOrgUsername)

    // A reference to an unset variable degrades to the empty string (anonymous).
    settings = Settings().copy(_languageToolOrgApiKey = "\${LTEX_DEFINITELY_UNSET_VAR_XYZ}")
    assertEquals("", settings.languageToolOrgApiKey)

    // Non-reference values are returned verbatim: a plain literal, and a value
    // that merely contains "${" without being a whole-value reference.
    settings = Settings().copy(_languageToolOrgApiKey = "literal-key")
    assertEquals("literal-key", settings.languageToolOrgApiKey)
    settings = Settings().copy(_languageToolOrgApiKey = "prefix-\${$name}")
    assertEquals("prefix-\${$name}", settings.languageToolOrgApiKey)
  }

  @Test
  fun testNormalizeLanguageShortCode() {
    assertEquals("auto", Settings.normalizeLanguageShortCode("auto"))
    assertEquals("auto", Settings.normalizeLanguageShortCode("Auto"))
    assertEquals("auto", Settings.normalizeLanguageShortCode("AUTO"))

    assertEquals("en-US", Settings.normalizeLanguageShortCode("en-US"))
    assertEquals("en-US", Settings.normalizeLanguageShortCode("en-us"))
    assertEquals("en-US", Settings.normalizeLanguageShortCode("EN-US"))
    assertEquals("de-DE", Settings.normalizeLanguageShortCode("de-de"))

    assertEquals("fr", Settings.normalizeLanguageShortCode("fr-FR"))
    assertEquals("fr", Settings.normalizeLanguageShortCode("FR-fr"))
    assertEquals("it", Settings.normalizeLanguageShortCode("it-IT"))

    assertEquals("ca-ES-valencia", Settings.normalizeLanguageShortCode("CA-es-valencia"))
    // The rest-tail (third component, e.g. a variant subtag like `valencia`) is
    // lowercased to match LanguageTool's registered form — otherwise LT's
    // tag-matching could miss the Valencian variant.
    assertEquals("ca-ES-valencia", Settings.normalizeLanguageShortCode("CA-ES-VALENCIA"))
    assertEquals("ca-ES-valencia", Settings.normalizeLanguageShortCode("ca-ES-Valencia"))

    assertEquals("en-US", Settings.normalizeLanguageShortCode("  en-US  "))
    assertEquals("auto", Settings.normalizeLanguageShortCode("  Auto  "))

    assertEquals("zz-ZZ", Settings.normalizeLanguageShortCode("zz-ZZ"))
  }

  @Test
  fun testCanonicalizeLanguageTag() {
    // Variant form must be preserved even when LT does not register that exact variant,
    // because preferredVariants values are forwarded to the LT HTTP server, not resolved
    // locally against Languages.isLanguageSupported.
    assertEquals("en-US", Settings.canonicalizeLanguageTag("en-us"))
    assertEquals("en-US", Settings.canonicalizeLanguageTag("  EN-us  "))
    assertEquals("fr-FR", Settings.canonicalizeLanguageTag("fr-fr"))
    assertEquals("fr-FR", Settings.canonicalizeLanguageTag("FR-FR"))
    // Three-component tags: lang lowercase, region uppercase, rest lowercase.
    // Matches LT's registered form for Valencian (ca-ES-valencia).
    assertEquals("ca-ES-valencia", Settings.canonicalizeLanguageTag("ca-ES-valencia"))
    assertEquals("ca-ES-valencia", Settings.canonicalizeLanguageTag("CA-ES-VALENCIA"))
    assertEquals("ca-ES-valencia", Settings.canonicalizeLanguageTag("ca-es-Valencia"))
    // Non-matching input is returned unchanged after trimming.
    assertEquals("not a tag", Settings.canonicalizeLanguageTag("  not a tag  "))
  }

  @Test
  fun testPromoteToPreferredVariant() {
    val variants = listOf("en-US", "de-DE", "pt-BR")
    // Bare -> matching variant.
    assertEquals("en-US", Settings.promoteToPreferredVariant("en", variants))
    assertEquals("de-DE", Settings.promoteToPreferredVariant("de", variants))
    assertEquals("pt-BR", Settings.promoteToPreferredVariant("pt", variants))
    // Bare without a match stays bare.
    assertEquals("fr", Settings.promoteToPreferredVariant("fr", variants))
    // Already a variant -> untouched (even if a different variant is in the list).
    assertEquals("en-GB", Settings.promoteToPreferredVariant("en-GB", variants))
    // Empty list -> no-op.
    assertEquals("en", Settings.promoteToPreferredVariant("en", emptyList()))
    // First match wins.
    assertEquals(
      "en-GB",
      Settings.promoteToPreferredVariant("en", listOf("en-GB", "en-US")),
    )
  }

  @Test
  fun testDefaultPreferredVariants() {
    assertEquals(listOf("en-US", "de-DE", "pt-BR"), Settings().preferredVariants)
  }

  @Test
  fun testMergePreferredVariants() {
    // Null / missing user input -> defaults unchanged.
    assertEquals(listOf("en-US", "de-DE", "pt-BR"), Settings.mergePreferredVariants(null))

    // Empty user list still yields defaults (explicit "[]" does not mean "strip all" —
    // users cannot lose variant coverage for spell-check-requiring bases).
    assertEquals(listOf("en-US", "de-DE", "pt-BR"), Settings.mergePreferredVariants(emptyList()))

    // Override at the base-language level; unrelated defaults are preserved in order.
    assertEquals(
      listOf("en-GB", "de-DE", "pt-BR"),
      Settings.mergePreferredVariants(listOf("en-GB")),
    )

    // Two overrides at once, third default preserved.
    assertEquals(
      listOf("en-GB", "de-AT", "pt-BR"),
      Settings.mergePreferredVariants(listOf("en-GB", "de-AT")),
    )

    // New base language is appended after defaults.
    assertEquals(
      listOf("en-US", "de-DE", "pt-BR", "nl-NL"),
      Settings.mergePreferredVariants(listOf("nl-NL")),
    )

    // Last user entry wins per base — matches LT server's iteration semantics.
    assertEquals(
      listOf("en-GB", "de-DE", "pt-BR"),
      Settings.mergePreferredVariants(listOf("en-US", "en-GB")),
    )

    // Bare entries are dropped — LT's /check rejects them with BadRequestException.
    assertEquals(
      listOf("en-US", "de-DE", "pt-BR"),
      Settings.mergePreferredVariants(listOf("en")),
    )
  }

  companion object {
    private const val WORKSPACE_FOLDER = "\${workspaceFolder}"

    private fun compareSettings(
      settings: Settings,
      otherSettings: Settings,
      differenceRelevant: Boolean,
    ): Settings {
      val settings2: Settings = settings.copy()
      val otherSettings2: Settings = otherSettings.copy()

      assertEquals(settings.hashCode(), settings2.hashCode())
      assertEquals(otherSettings.hashCode(), otherSettings2.hashCode())

      assertEquals(settings2, settings)
      assertEquals(settings, settings2)
      assertEquals(otherSettings2, otherSettings)
      assertEquals(otherSettings, otherSettings2)
      assertNotEquals(otherSettings, settings)
      assertNotEquals(settings, otherSettings)
      assertNotEquals(otherSettings, settings2)
      assertNotEquals(settings2, otherSettings)
      assertNotEquals(otherSettings2, settings)
      assertNotEquals(settings, otherSettings2)
      assertNotEquals(otherSettings2, settings2)
      assertNotEquals(settings2, otherSettings2)

      assertTrue(settings.getDifferencesRelevantForLanguageTool(settings2).isEmpty())
      assertTrue(settings2.getDifferencesRelevantForLanguageTool(settings).isEmpty())
      assertTrue(otherSettings.getDifferencesRelevantForLanguageTool(otherSettings2).isEmpty())
      assertTrue(otherSettings2.getDifferencesRelevantForLanguageTool(otherSettings).isEmpty())
      assertEquals(
        !differenceRelevant,
        settings.getDifferencesRelevantForLanguageTool(otherSettings).isEmpty(),
      )
      assertEquals(
        !differenceRelevant,
        otherSettings.getDifferencesRelevantForLanguageTool(settings).isEmpty(),
      )
      assertEquals(
        !differenceRelevant,
        settings2.getDifferencesRelevantForLanguageTool(otherSettings).isEmpty(),
      )
      assertEquals(
        !differenceRelevant,
        otherSettings.getDifferencesRelevantForLanguageTool(settings2).isEmpty(),
      )
      assertEquals(
        !differenceRelevant,
        settings.getDifferencesRelevantForLanguageTool(otherSettings2).isEmpty(),
      )
      assertEquals(
        !differenceRelevant,
        otherSettings2.getDifferencesRelevantForLanguageTool(settings).isEmpty(),
      )
      assertEquals(
        !differenceRelevant,
        settings2.getDifferencesRelevantForLanguageTool(otherSettings2).isEmpty(),
      )
      assertEquals(
        !differenceRelevant,
        otherSettings2.getDifferencesRelevantForLanguageTool(settings2).isEmpty(),
      )

      return settings2
    }
  }

  @Test
  @Suppress("LongMethod")
  fun testFromJson() {
    val bibtexFields = JsonObject()
    bibtexFields.addProperty("bibtexField", false)

    val bibtex = JsonObject()
    bibtex.add("fields", bibtexFields)

    val latexEnvironments = JsonObject()
    latexEnvironments.addProperty("latexEnvironment", "ignore")

    val latexCommands = JsonObject()
    latexCommands.addProperty("\\latexCommand{}", "ignore")

    val latex = JsonObject()
    latex.add("commands", latexCommands)
    latex.add("environments", latexEnvironments)

    val markdownNodes = JsonObject()
    markdownNodes.addProperty("markdownNode", "ignore")

    val markdown = JsonObject()
    markdown.add("nodes", markdownNodes)

    val additionalRules = JsonObject()
    additionalRules.addProperty("enablePickyRules", true)

    val jsonSettings = JsonObject()
    jsonSettings.addProperty("enabled", false)
    jsonSettings.add("bibtex", bibtex)
    jsonSettings.add("latex", latex)
    jsonSettings.add("markdown", markdown)
    jsonSettings.add("additionalRules", additionalRules)

    val englishDictionary = JsonArray()
    englishDictionary.add("wordone")
    englishDictionary.add("wordtwo")
    englishDictionary.add("-wordone")

    val dictionary = JsonObject()
    dictionary.add("en-US", englishDictionary)

    val hiddenFalsePositiveRule = JsonObject()
    hiddenFalsePositiveRule.addProperty("rule", "rule")
    hiddenFalsePositiveRule.addProperty("sentence", "sentence")

    val englishHiddenFalsePositives = JsonArray()
    englishHiddenFalsePositives.add(hiddenFalsePositiveRule)

    var hiddenFalsePositives = JsonObject()
    hiddenFalsePositives.add("en-US", englishHiddenFalsePositives)

    var jsonWorkspaceSpecificSettings = JsonObject()
    jsonWorkspaceSpecificSettings.add("dictionary", dictionary)
    jsonWorkspaceSpecificSettings.add("hiddenFalsePositives", hiddenFalsePositives)

    var settings: Settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(emptySet<Any>(), settings.enabled)
    assertEquals(setOf("wordtwo"), settings.dictionary)
    assertEquals(setOf(HiddenFalsePositive("rule", "sentence")), settings.hiddenFalsePositives)
    assertEquals(mapOf(Pair("bibtexField", false)), settings.bibtexFields)
    assertEquals(mapOf(Pair("\\latexCommand{}", "ignore")), settings.latexCommands)
    assertEquals(mapOf(Pair("latexEnvironment", "ignore")), settings.latexEnvironments)
    assertEquals(mapOf(Pair("markdownNode", "ignore")), settings.markdownNodes)
    assertEquals(true, settings.enablePickyRules)

    // See https://github.com/ltex-plus/vscode-ltex-plus/issues/165
    val vscodeLTeXJSON = JsonArray()
    vscodeLTeXJSON.add("{\"rule\": \"rule\", \"sentence\": \"sentence\"}")
    hiddenFalsePositives = JsonObject()
    hiddenFalsePositives.add("en-US", vscodeLTeXJSON)
    jsonWorkspaceSpecificSettings = JsonObject()
    jsonWorkspaceSpecificSettings.add("hiddenFalsePositives", hiddenFalsePositives)
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(setOf(HiddenFalsePositive("rule", "sentence")), settings.hiddenFalsePositives)

    jsonSettings.addProperty("diagnosticSeverity", "error")
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(mapOf(Pair("default", DiagnosticSeverity.Error)), settings.diagnosticSeverity)

    jsonSettings.addProperty("diagnosticSeverity", "warning")
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(mapOf(Pair("default", DiagnosticSeverity.Warning)), settings.diagnosticSeverity)

    jsonSettings.addProperty("diagnosticSeverity", "information")
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(
      mapOf(Pair("default", DiagnosticSeverity.Information)),
      settings.diagnosticSeverity,
    )

    jsonSettings.addProperty("diagnosticSeverity", "hint")
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(mapOf(Pair("default", DiagnosticSeverity.Hint)), settings.diagnosticSeverity)

    val diagnosticSeverity = JsonObject()
    diagnosticSeverity.addProperty("ruleId", "warning")
    diagnosticSeverity.addProperty("default", "error")

    jsonSettings.add("diagnosticSeverity", diagnosticSeverity)
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(
      mapOf(Pair("ruleId", DiagnosticSeverity.Warning), Pair("default", DiagnosticSeverity.Error)),
      settings.diagnosticSeverity,
    )

    jsonSettings.addProperty("checkFrequency", "edit")
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(Settings.CheckFrequency.Edit, settings.checkFrequency)

    jsonSettings.addProperty("checkFrequency", "save")
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(Settings.CheckFrequency.Save, settings.checkFrequency)

    jsonSettings.addProperty("checkFrequency", "manual")
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    assertEquals(Settings.CheckFrequency.Manual, settings.checkFrequency)

    val preferredVariantsArray = JsonArray()
    preferredVariantsArray.add("en-gb")
    preferredVariantsArray.add("DE-at")
    jsonSettings.add("preferredVariants", preferredVariantsArray)
    settings = Settings.fromJson(jsonSettings, jsonWorkspaceSpecificSettings)
    // Each entry is canonicalised (lang lowercase + region uppercase, variant preserved)
    // and merged with DEFAULT_PREFERRED_VARIANTS: en-GB and de-AT override the default
    // en-US and de-DE; the default pt-BR is kept since the user did not specify a
    // Portuguese variant.
    assertEquals(listOf("en-GB", "de-AT", "pt-BR"), settings.preferredVariants)
  }
}
