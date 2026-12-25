/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.server

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.bsplines.ltexls.languagetool.LanguageToolRuleMatch
import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.settings.SettingsManager
import org.eclipse.lsp4j.CodeActionContext
import org.eclipse.lsp4j.CodeActionParams
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.languagetool.rules.RuleMatch
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CodeActionProviderTest {
  // In server-managed mode a quick fix can only be carried out when the setting
  // has a ":"-prefixed external file for the document's language. Lean clients
  // discard a failed command result without showing it, so offering an action
  // that is certain to fail would look like success and silently do nothing.
  @Test
  fun testExternalFileCodeActionsAreWithheldWhenNoFileIsConfigured() {
    // Server-managed, no external file configured anywhere: withhold all three.
    assertEquals(emptySet(), persistingCommandsOffered(serverManaged = true, externalFile = null))

    val externalFile: File = File.createTempFile("ltex-guard-", ".txt")

    try {
      // Server-managed with a file for the document's language: offer them again.
      assertEquals(
        PERSISTING_COMMANDS,
        persistingCommandsOffered(serverManaged = true, externalFile = externalFile),
      )

      // Editor-managed (the default): the client performs the write, so a missing
      // external file must not withhold anything.
      assertEquals(
        PERSISTING_COMMANDS,
        persistingCommandsOffered(serverManaged = false, externalFile = null),
      )
    } finally {
      externalFile.delete()
    }
  }

  // A hidden false positive stores its sentence as a pattern in which every
  // placeholder matches any placeholder, so that it still applies after an
  // earlier citation or formula is added and the numbers shift.
  @Test
  fun testHiddenFalsePositivePatternMatchesAnyCitationNumber() {
    val document: LtexTextDocumentItem =
      DocumentCheckerTest.createDocument(
        "latex",
        "This is an unknownword~\\cite{a} and~\\cites{b}{c}.\n",
      )
    val settingsManager = SettingsManager()
    val checkingResult: Pair<List<LanguageToolRuleMatch>, List<AnnotatedTextFragment>> =
      DocumentChecker(settingsManager).check(document)
    val params =
      CodeActionParams(
        TextDocumentIdentifier(document.uri),
        Range(Position(0, 0), Position(100, 0)),
        CodeActionContext(emptyList()),
      )

    val arguments: JsonObject =
      CodeActionProvider(settingsManager)
        .generate(params, document, checkingResult)
        .mapNotNull { it.right?.command }
        .single { it.command == "_ltex.hideFalsePositives" }
        .arguments
        .single() as JsonObject
    val falsePositive: JsonObject =
      JsonParser
        .parseString(
          arguments.getAsJsonObject("falsePositives").getAsJsonArray("en-US")[0].asString,
        ).asJsonObject
    val sentencePattern = Regex(falsePositive.get("sentence").asString)

    assertTrue(sentencePattern.matches("This is an unknownword\u00a0[0] and\u00a0[1, 2]."))
    assertTrue(sentencePattern.matches("This is an unknownword\u00a0[5] and\u00a0[8, 9]."))
  }

  // A spelling match on the placeholder of a formula offers no dictionary entry:
  // the placeholder's number changes when the text above it changes.
  @Test
  fun testPlaceholderIsNotOfferedForDictionary() {
    val code = "We use \$x\$ here.\n"
    val fragments: List<AnnotatedTextFragment> = check("latex", code)
    assertEquals("We use Ina0 here. ", fragments[0].annotatedText.plainText)

    assertFalse(offersDictionary(code, fragments, "\$x\$"))
    assertTrue(offersDictionary(code, fragments, "here"))
  }

  // A word in the text inside a formula can be added to the dictionary, although
  // its position lies inside the formula's placeholder. So can a word in prose
  // that looks like a placeholder.
  @Test
  fun testWordInFormulaIsOfferedForDictionary() {
    val code = "The speed \$v_\\text{maxximum}\$ is high, says Ina2.\n"
    val fragments: List<AnnotatedTextFragment> = check("latex", code)
    assertEquals(1, fragments[0].labels.size)

    assertTrue(offersDictionary(code, fragments, "maxximum"))
    assertTrue(offersDictionary(code, fragments, "Ina2"))
    assertFalse(offersDictionary(code, fragments, "\$v_\\text{maxximum}\$"))
  }

  // Labels nest: the text of an Org footnote is a label, and a formula in it adds
  // its own. A word in the formula's text lies in both, and the formula's label,
  // the innermost, decides: the word can be added to the dictionary.
  @Test
  fun testWordInFormulaInFootnoteIsOfferedForDictionary() {
    val code = "Text[fn:: see \$v_\\text{maxximum}\$ here] end.\n"
    val fragments: List<AnnotatedTextFragment> = check("org", code)
    assertEquals(2, fragments[0].labels.size)

    val from: Int = code.indexOf("maxximum")
    assertEquals("maxximum", fragments[0].getSubstringOfPlainText(from, from + 8))
    assertTrue(offersDictionary(code, fragments, "maxximum"))
    assertTrue(offersDictionary(code, fragments, "here"))
  }

  private fun check(
    codeLanguageId: String,
    code: String,
  ): List<AnnotatedTextFragment> =
    DocumentChecker(SettingsManager())
      .check(DocumentCheckerTest.createDocument(codeLanguageId, code))
      .second

  private fun offersDictionary(
    code: String,
    fragments: List<AnnotatedTextFragment>,
    word: String,
  ): Boolean {
    val document: LtexTextDocumentItem = fragments[0].document
    val match: LanguageToolRuleMatch =
      LanguageToolRuleMatch.fromLanguageTool(
        "MORFOLOGIK_RULE_EN_US",
        null,
        code.indexOf(word),
        code.indexOf(word) + word.length,
        "Possible spelling mistake found.",
        emptyList(),
        RuleMatch.Type.Hint,
        fragments[0],
      )
    val params =
      CodeActionParams(
        TextDocumentIdentifier(document.uri),
        Range(Position(0, 0), Position(100, 0)),
        CodeActionContext(emptyList()),
      )
    return CodeActionProvider(SettingsManager())
      .generate(params, document, Pair(listOf(match), fragments))
      .any { it.right?.command?.command == "_ltex.addToDictionary" }
  }

  companion object {
    private val PERSISTING_COMMANDS: Set<String> =
      setOf("_ltex.addToDictionary", "_ltex.disableRules", "_ltex.hideFalsePositives")

    private val EXTERNAL_FILE_SETTINGS: List<String> =
      listOf("dictionary", "disabledRules", "hiddenFalsePositives")

    // Runs the code action generator over a document containing an unknown word
    // and returns which of the three persisting commands were offered.
    private fun persistingCommandsOffered(
      serverManaged: Boolean,
      externalFile: File?,
    ): Set<String> {
      val document: LtexTextDocumentItem =
        DocumentCheckerTest.createDocument("markdown", "This is an unknownword.\n")
      val settingsManager = SettingsManager()
      val checkingResult: Pair<List<LanguageToolRuleMatch>, List<AnnotatedTextFragment>> =
        DocumentChecker(settingsManager).check(document)

      if (externalFile != null) {
        settingsManager.settings = Settings.fromJson(buildSettings(externalFile), null, true)
      }

      val params =
        CodeActionParams(
          TextDocumentIdentifier(document.uri),
          Range(Position(0, 0), Position(100, 0)),
          CodeActionContext(emptyList()),
        )

      val codeActionProvider = CodeActionProvider(settingsManager)
      codeActionProvider.serverManagesExternalFiles = serverManaged

      return codeActionProvider
        .generate(params, document, checkingResult)
        .mapNotNull { it.right?.command?.command }
        .filter { it.startsWith("_ltex.") }
        .toSet()
    }

    // { <setting>: { "en-US": [":<path>"] } } for each writable setting.
    private fun buildSettings(externalFile: File): JsonObject {
      val jsonSettings = JsonObject()

      for (settingName: String in EXTERNAL_FILE_SETTINGS) {
        val entries = JsonArray()
        entries.add(":" + externalFile.absolutePath)
        val byLanguage = JsonObject()
        byLanguage.add("en-US", entries)
        jsonSettings.add(settingName, byLanguage)
      }

      return jsonSettings
    }
  }
}
