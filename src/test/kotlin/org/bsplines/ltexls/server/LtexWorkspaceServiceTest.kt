/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.server

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.bsplines.ltexls.client.MockLtexLanguageClient
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.tools.I18n
import org.bsplines.ltexls.tools.Logging
import org.eclipse.lsp4j.DidChangeConfigurationParams
import org.eclipse.lsp4j.DidChangeWatchedFilesParams
import org.eclipse.lsp4j.DidChangeWorkspaceFoldersParams
import org.eclipse.lsp4j.ExecuteCommandParams
import org.eclipse.lsp4j.InitializeParams
import org.eclipse.lsp4j.WorkspaceFolder
import org.eclipse.lsp4j.WorkspaceFoldersChangeEvent
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LtexWorkspaceServiceTest {
  @Test
  fun testMiscellaneous() {
    val server = LtexLanguageServer()
    val service = LtexWorkspaceService(server)
    val settings = JsonObject()
    settings.add("ltex", JsonObject())
    service.didChangeConfiguration(DidChangeConfigurationParams(settings))

    service.didChangeWatchedFiles(DidChangeWatchedFilesParams())

    val params = ExecuteCommandParams("_ltex.foobar", emptyList())
    val result: JsonObject = (service.executeCommand(params).get() as JsonElement).asJsonObject
    assertFalse(result["success"].asBoolean)
  }

  @Test
  fun testCheckDocument() {
    assertCheckDocumentResult("invalid_uri", false)
    assertCheckDocumentResult("file:///non_existent_path", false)

    for (extension: String in listOf(".bib", ".md", ".org", ".Rnw", ".rst", ".tex", ".typ")) {
      val tmpFile: File = File.createTempFile("ltex-", extension)

      try {
        assertCheckDocumentResult(tmpFile.toURI().toString(), true)
      } finally {
        if (!tmpFile.delete()) {
          Logging.LOGGER.warning(
            I18n.format("couldNotDeleteTemporaryFile", tmpFile.toPath().toString()),
          )
        }
      }
    }
  }

  @Test
  fun testGetServerStatus() {
    val server = LtexLanguageServer()
    val service = LtexWorkspaceService(server)
    val params = ExecuteCommandParams("_ltex.getServerStatus", emptyList())
    val result: JsonObject = (service.executeCommand(params).get() as JsonElement).asJsonObject

    assertTrue(result["success"].asBoolean)
    assertTrue(result["processId"].asLong >= 0)
    assertTrue(result["wallClockDuration"].asDouble >= 0)
    if (result.has("cpuUsage")) assertTrue(result["cpuUsage"].asDouble >= 0)
    if (result.has("cpuDuration")) assertTrue(result["cpuDuration"].asDouble >= 0)
    assertTrue(result["usedMemory"].asDouble >= 0)
    assertTrue(result["totalMemory"].asDouble >= 0)
  }

  @Test
  fun testGetCommandNamesGatesExternalFileCommands() {
    val externalFileCommands =
      listOf("_ltex.addToDictionary", "_ltex.disableRules", "_ltex.hideFalsePositives")
    // Editor-managed (default): commands NOT advertised, init response unchanged.
    for (command: String in externalFileCommands) {
      assertFalse(LtexWorkspaceService.getCommandNames().contains(command))
      assertFalse(LtexWorkspaceService.getCommandNames(false).contains(command))
    }
    // Server-managed: all three advertised so thin clients can invoke them.
    for (command: String in externalFileCommands) {
      assertTrue(LtexWorkspaceService.getCommandNames(true).contains(command))
    }
  }

  @Test
  fun testAddToDictionaryCommandAppendsToExternalFile() {
    val dictionaryFile: File = File.createTempFile("ltex-dict-", ".txt")
    dictionaryFile.writeText("existingword\n")

    try {
      val server = LtexLanguageServer()
      server.settingsManager.settings =
        Settings.fromJson(
          buildSettings("dictionary", ":" + dictionaryFile.absolutePath),
          null,
          true,
        )
      val service = LtexWorkspaceService(server)

      val arguments: JsonObject = buildCommandArguments("words", "newword")
      val response: Any = service.executeAddToDictionaryCommand(arguments).get()
      val result: JsonObject = (response as JsonElement).asJsonObject

      assertTrue(result["success"].asBoolean)
      val content: String = dictionaryFile.readText()
      assertTrue(content.contains("existingword"))
      assertTrue(content.contains("newword"))
    } finally {
      dictionaryFile.delete()
    }
  }

  @Test
  fun testDisableRulesCommandAppendsToExternalFile() {
    val rulesFile: File = File.createTempFile("ltex-rules-", ".txt")

    try {
      val server = LtexLanguageServer()
      server.settingsManager.settings =
        Settings.fromJson(
          buildSettings("disabledRules", ":" + rulesFile.absolutePath),
          null,
          true,
        )
      val service = LtexWorkspaceService(server)

      val arguments: JsonObject = buildCommandArguments("ruleIds", "SOME_RULE")
      val response: Any = service.executeDisableRulesCommand(arguments).get()
      val result: JsonObject = (response as JsonElement).asJsonObject

      assertTrue(result["success"].asBoolean)
      assertTrue(rulesFile.readText().contains("SOME_RULE"))
    } finally {
      rulesFile.delete()
    }
  }

  @Test
  fun testHideFalsePositivesCommandAppendsToExternalFile() {
    val falsePositivesFile: File = File.createTempFile("ltex-fp-", ".txt")

    try {
      val server = LtexLanguageServer()
      server.settingsManager.settings =
        Settings.fromJson(
          buildSettings("hiddenFalsePositives", ":" + falsePositivesFile.absolutePath),
          null,
          true,
        )
      val service = LtexWorkspaceService(server)

      val falsePositive = "{\"rule\":\"SOME_RULE\",\"sentence\":\"^Foo\$\"}"
      val arguments: JsonObject = buildCommandArguments("falsePositives", falsePositive)
      val response: Any = service.executeHideFalsePositivesCommand(arguments).get()
      val result: JsonObject = (response as JsonElement).asJsonObject

      assertTrue(result["success"].asBoolean)
      assertTrue(falsePositivesFile.readText().contains("SOME_RULE"))
    } finally {
      falsePositivesFile.delete()
    }
  }

  // All four object-payload commands share one argument gate, so all four must
  // reject a payload the server cannot interpret rather than abort the request.
  @Test
  fun testCommandsRejectMissingOrIncompatibleArguments() {
    val service = LtexWorkspaceService(LtexLanguageServer())

    val nonPrimitiveUri = JsonObject()
    nonPrimitiveUri.add("uri", JsonArray())

    val invalidArgumentLists: List<List<Any>?> =
      listOf(
        null,
        emptyList(),
        listOf(JsonArray()),
        listOf(JsonObject()),
      )

    for (command: String in COMMANDS_TAKING_AN_OBJECT) {
      for (arguments in invalidArgumentLists) {
        assertInvalidArguments(service, command, arguments)
      }
    }

    // `uri` is the one key _ltex.checkDocument requires; the other three ignore it.
    assertInvalidArguments(service, "_ltex.checkDocument", listOf(nonPrimitiveUri))
  }

  // The entries key is a { language: [entry, ...] } object. Gson throws rather than
  // returning null on the wrong shape, so each level needs a guard.
  @Test
  fun testExternalFileCommandsRejectMalformedEntries() {
    val service = LtexWorkspaceService(LtexLanguageServer())

    val entriesNotAnObject = JsonObject()
    entriesNotAnObject.add("words", JsonArray())

    val languageNotAnArray = JsonObject()
    val notAnArray = JsonObject()
    notAnArray.addProperty("en-US", "newword")
    languageNotAnArray.add("words", notAnArray)

    val entryNotAPrimitive = JsonObject()
    val arrayOfObjects = JsonArray()
    arrayOfObjects.add(JsonObject())
    val byLanguage = JsonObject()
    byLanguage.add("en-US", arrayOfObjects)
    entryNotAPrimitive.add("words", byLanguage)

    // A payload missing the entries key entirely, plus the three wrong shapes.
    val malformedPayloads =
      listOf(JsonObject(), entriesNotAnObject, languageNotAnArray, entryNotAPrimitive)

    for (argument in malformedPayloads) {
      assertInvalidArguments(service, "_ltex.addToDictionary", listOf(argument))
    }
  }

  // A "${workspaceFolder}" external file is the one in the workspace folder that
  // contains the document, for reading it and for the quick fix that writes to it.
  // The settings the quick fix finds are those of the last check, here of a
  // document in the other folder, so the command must resolve the file from its
  // own URI.
  @Test
  fun testWorkspaceFolderFileFollowsTheDocumentsWorkspaceFolder() {
    val root: Path = Files.createTempDirectory("ltex-workspace-")

    try {
      val folderA: Path = Files.createDirectory(root.resolve("a"))
      val folderB: Path = Files.createDirectory(root.resolve("b"))
      Files.writeString(folderA.resolve("dictionary.txt"), "qwertyunknown\n")

      val server: LtexLanguageServer = initializeServer(listOf(folderA, folderB))
      val settings: JsonObject = buildSettings("dictionary", ":\${workspaceFolder}/dictionary.txt")
      server.connect(MockLtexLanguageClient(settings))
      val documentA: LtexTextDocumentItem = createDocument(server, folderA)
      val documentB: LtexTextDocumentItem = createDocument(server, folderB)

      // Control: folder B has no dictionary file, so the word is flagged there.
      assertTrue(documentB.checkWithoutCache().first.isNotEmpty())
      assertTrue(documentA.checkWithoutCache().first.isEmpty())

      val arguments: JsonObject = buildCommandArguments("words", "qwertyunknown")
      arguments.addProperty("uri", documentB.uri)
      val response: Any = server.ltexWorkspaceService.executeAddToDictionaryCommand(arguments).get()
      assertTrue((response as JsonElement).asJsonObject["success"].asBoolean)

      assertEquals("qwertyunknown", Files.readString(folderB.resolve("dictionary.txt")).trim())
      assertEquals("qwertyunknown\n", Files.readString(folderA.resolve("dictionary.txt")))
      assertTrue(documentB.checkWithoutCache().first.isEmpty())
    } finally {
      root.toFile().deleteRecursively()
    }
  }

  @Test
  fun testWorkspaceFolderOfDocument() {
    val root: Path = Files.createTempDirectory("ltex-workspace-")

    try {
      val folderA: Path = root.resolve("a")
      val nestedFolder: Path = folderA.resolve("nested")
      val folderB: Path = root.resolve("b")
      val server: LtexLanguageServer = initializeServer(listOf(folderA, nestedFolder, folderB))

      assertEquals(folderA, server.getWorkspaceFolderPath(fileUri(folderA.resolve("doc.md"))))
      assertEquals(
        nestedFolder,
        server.getWorkspaceFolderPath(fileUri(nestedFolder.resolve("doc.md"))),
      )
      assertEquals(
        folderB,
        server.getWorkspaceFolderPath(fileUri(folderB.resolve("sub").resolve("doc.md"))),
      )

      // Folders are compared by path components, not as strings.
      assertNull(server.getWorkspaceFolderPath(fileUri(root.resolve("a-sibling").resolve("x.md"))))
      assertNull(server.getWorkspaceFolderPath(fileUri(root.resolve("doc.md"))))
      assertNull(server.getWorkspaceFolderPath("untitled:Untitled-1"))

      // VS Code writes a Windows drive letter in lower case with the colon
      // percent-encoded, as in file:///d%3A/folder/doc.md.
      if (File.separatorChar == '\\') {
        val vscodeUri: String =
          fileUri(folderA.resolve("doc.md")).replace(Regex("^file:///([A-Za-z]):/")) {
            "file:///${it.groupValues[1].lowercase()}%3A/"
          }
        assertEquals(folderA, server.getWorkspaceFolderPath(vscodeUri))
      }
    } finally {
      Files.delete(root)
    }
  }

  // A client may name the workspace folder through a symbolic link and the
  // document by its real path, or the other way round. Creating a link can need
  // rights that a Windows user lacks; the test then checks nothing.
  @Suppress("SwallowedException")
  @Test
  fun testWorkspaceFolderReachedThroughSymbolicLink() {
    val root: Path = Files.createTempDirectory("ltex-workspace-")

    try {
      val realFolder: Path = Files.createDirectory(root.resolve("real"))
      val linkedFolder: Path = root.resolve("link")

      try {
        Files.createSymbolicLink(linkedFolder, realFolder)
      } catch (e: UnsupportedOperationException) {
        return
      } catch (e: IOException) {
        return
      }

      val linkedServer: LtexLanguageServer = initializeServer(listOf(linkedFolder))
      assertEquals(
        linkedFolder,
        linkedServer.getWorkspaceFolderPath(fileUri(realFolder.resolve("doc.md"))),
      )

      val realServer: LtexLanguageServer = initializeServer(listOf(realFolder))
      assertEquals(
        realFolder,
        realServer.getWorkspaceFolderPath(fileUri(linkedFolder.resolve("sub").resolve("doc.md"))),
      )
    } finally {
      root.toFile().deleteRecursively()
    }
  }

  @Test
  fun testWorkspaceFoldersFromRootUriAndChangeNotifications() {
    val root: Path = Files.createTempDirectory("ltex-workspace-")

    try {
      val folderA: Path = root.resolve("a")
      val folderB: Path = root.resolve("b")

      // A client without workspace folders sends only rootUri.
      val server: LtexLanguageServer = initializeServer(null, fileUri(folderA))
      assertEquals(listOf(folderA), server.workspaceFolderPaths)

      server.ltexWorkspaceService.didChangeWorkspaceFolders(
        DidChangeWorkspaceFoldersParams(
          WorkspaceFoldersChangeEvent(
            listOf(WorkspaceFolder(fileUri(folderB), "b")),
            listOf(WorkspaceFolder(fileUri(folderA), "a")),
          ),
        ),
      )
      assertEquals(listOf(folderB), server.workspaceFolderPaths)
      assertNull(server.getWorkspaceFolderPath(fileUri(folderA.resolve("doc.md"))))
      assertEquals(folderB, server.getWorkspaceFolderPath(fileUri(folderB.resolve("doc.md"))))

      // Without any workspace folder, nothing is resolved against one.
      assertEquals(emptyList(), initializeServer(emptyList()).workspaceFolderPaths)
    } finally {
      Files.delete(root)
    }
  }

  @Test
  fun testAddToDictionaryCommandFailsWithoutExternalFile() {
    val server = LtexLanguageServer()
    // Dictionary has only a literal word, no ":"-prefixed external file entry.
    server.settingsManager.settings =
      Settings.fromJson(buildSettings("dictionary", "plainword"), null, true)
    val service = LtexWorkspaceService(server)

    val arguments: JsonObject = buildCommandArguments("words", "newword")
    val response: Any = service.executeAddToDictionaryCommand(arguments).get()
    val result: JsonObject = (response as JsonElement).asJsonObject

    assertFalse(result["success"].asBoolean)
  }

  companion object {
    private val COMMANDS_TAKING_AN_OBJECT =
      listOf(
        "_ltex.checkDocument",
        "_ltex.addToDictionary",
        "_ltex.disableRules",
        "_ltex.hideFalsePositives",
      )

    // A server initialized with the given workspace folders or rootUri, managing
    // external files itself (ltex.externalFiles.managedByEditor: false).
    private fun initializeServer(
      workspaceFolders: List<Path>?,
      rootUri: String? = null,
    ): LtexLanguageServer {
      val server = LtexLanguageServer()
      val params = InitializeParams()
      params.workspaceFolders =
        workspaceFolders?.map { WorkspaceFolder(fileUri(it), it.fileName.toString()) }
      params.rootUri = rootUri
      params.initializationOptions =
        JsonParser.parseString("""{"ltex": {"externalFiles": {"managedByEditor": false}}}""")
      server.initialize(params).get()
      return server
    }

    private fun createDocument(
      server: LtexLanguageServer,
      folder: Path,
    ): LtexTextDocumentItem =
      LtexTextDocumentItem(
        server,
        fileUri(folder.resolve("document.md")),
        "markdown",
        1,
        "This is a qwertyunknown in the text.\n",
      )

    private fun fileUri(path: Path): String = path.toUri().toString()

    private fun assertInvalidArguments(
      service: LtexWorkspaceService,
      command: String,
      arguments: List<Any>?,
    ) {
      val params = ExecuteCommandParams(command, arguments)
      val result: JsonObject = (service.executeCommand(params).get() as JsonElement).asJsonObject

      assertFalse(result["success"].asBoolean, command)
      assertEquals(
        I18n.format("invalidCommandArguments", command),
        result["errorMessage"].asString,
        command,
      )
    }

    // Builds { <settingName>: { "en-US": [entries...] } } — the ltex settings
    // section as the server receives it via workspace/configuration.
    private fun buildSettings(
      settingName: String,
      vararg enUsEntries: String,
    ): JsonObject {
      val entries = JsonArray()
      for (entry: String in enUsEntries) entries.add(entry)
      val setting = JsonObject()
      setting.add("en-US", entries)
      val jsonSettings = JsonObject()
      jsonSettings.add(settingName, setting)
      return jsonSettings
    }

    // Builds { uri, <argumentKey>: { "en-US": [entries...] } } — an external-file
    // quick-fix command's argument payload.
    private fun buildCommandArguments(
      argumentKey: String,
      vararg entries: String,
    ): JsonObject {
      val entryArray = JsonArray()
      for (entry: String in entries) entryArray.add(entry)
      val byLanguage = JsonObject()
      byLanguage.add("en-US", entryArray)
      val arguments = JsonObject()
      arguments.addProperty("uri", "file:///demo")
      arguments.add(argumentKey, byLanguage)
      return arguments
    }

    private fun assertCheckDocumentResult(
      uri: String,
      expected: Boolean,
    ) {
      val server = LtexLanguageServer()
      val service = LtexWorkspaceService(server)

      val argument = JsonObject()
      argument.addProperty("uri", uri)

      val range = JsonObject()

      val rangeStart = JsonObject()
      rangeStart.addProperty("line", 0)
      rangeStart.addProperty("character", 1)

      val rangeEnd = JsonObject()
      rangeEnd.addProperty("line", 2)
      rangeEnd.addProperty("character", 3)

      range.add("start", rangeStart)
      range.add("end", rangeEnd)

      argument.add("range", range)

      val params = ExecuteCommandParams("_ltex.checkDocument", listOf(argument))
      val result: JsonObject = (service.executeCommand(params).get() as JsonElement).asJsonObject

      assertFalse(result["success"].asBoolean)
      assertEquals(!expected, result.has("errorMessage"))
    }
  }
}
