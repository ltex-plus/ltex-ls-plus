/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import org.bsplines.ltexls.tools.Logging
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.Writer
import java.lang.management.ManagementFactory
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

// Thrown when the second process could not be started, exited, or answered a
// request with an error.
class LanguageToolChildProcessException(
  message: String,
  cause: Throwable? = null,
) : RuntimeException(message, cause)

// The side of the language server: a second process that checks with the
// bundled LanguageTool; see LanguageToolChildProcessServer. The process exits
// by itself when the language server closes its side or no longer runs.
class LanguageToolChildProcess internal constructor(
  private val process: Process?,
  private val reader: BufferedReader,
  private val writer: Writer,
  // The file with the class path that the process was started with. Deleted
  // after the first answer, when the process has read it.
  private var argumentFile: Path? = null,
) {
  private var stopped = false

  val pid: Long?
    get() = this.process?.pid()

  // Sends a request and waits for the answer. One request at a time.
  @Synchronized
  fun request(request: JsonObject): JsonObject {
    if (this.stopped) throw LanguageToolChildProcessException("the process has been stopped")
    val response: JsonObject = parseResponse(send(request.toString()))
    this.argumentFile?.let { Files.deleteIfExists(it) }
    this.argumentFile = null

    if (response.has("error")) {
      throw LanguageToolChildProcessException(response.get("error").asString)
    }

    return response
  }

  private fun send(line: String): String =
    try {
      this.writer.write(line)
      this.writer.write("\n")
      this.writer.flush()
      this.reader.readLine()
    } catch (e: IOException) {
      throw LanguageToolChildProcessException("the process cannot be reached", e)
    } ?: throw LanguageToolChildProcessException("the process exited")

  private fun parseResponse(line: String): JsonObject =
    try {
      JsonParser.parseString(line).asJsonObject
    } catch (e: JsonParseException) {
      throw LanguageToolChildProcessException("the process sent an answer that is not JSON", e)
    } catch (e: IllegalStateException) {
      throw LanguageToolChildProcessException("the process sent an answer that is not JSON", e)
    }

  // Closes this side, at which the process exits, and waits for it. A process
  // that has not exited after STOP_TIMEOUT_SECONDS is killed.
  @Synchronized
  fun stop() {
    if (this.stopped) return
    this.stopped = true

    try {
      this.writer.close()
    } catch (e: IOException) {
      Logging.LOGGER.fine("The second process had exited already: $e")
    }

    val process: Process = this.process ?: return

    if (!process.waitFor(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
      process.destroyForcibly()
      process.waitFor(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }
  }

  fun isAlive(): Boolean = this.process?.isAlive ?: !this.stopped

  companion object {
    private const val STOP_TIMEOUT_SECONDS = 5L
    private val HEAP_OPTION_REGEX = Regex("^-X(mx|ms|ss).*")

    // Starts the process with the Java executable, the class path and the heap
    // options (-Xms, -Xmx, -Xss) of this process. What the process logs goes to
    // the standard error output of this process.
    fun start(): LanguageToolChildProcess {
      val argumentFile: Path = createClassPathArgumentFile(System.getProperty("java.class.path"))
      return start(createCommand(argumentFile), argumentFile)
    }

    internal fun start(
      command: List<String>,
      argumentFile: Path? = null,
    ): LanguageToolChildProcess {
      val process: Process =
        try {
          ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        } catch (e: IOException) {
          throw LanguageToolChildProcessException("the process could not be started", e)
        }

      return LanguageToolChildProcess(
        process,
        BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8)),
        OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8),
        argumentFile,
      )
    }

    internal fun createCommand(argumentFile: Path): List<String> {
      val javaPath: String =
        ProcessHandle.current().info().command().orElseGet {
          Path.of(System.getProperty("java.home"), "bin", "java").toString()
        }
      val heapOptions: List<String> =
        ManagementFactory.getRuntimeMXBean().inputArguments.filter {
          HEAP_OPTION_REGEX.matches(it)
        }

      return listOf(javaPath) + heapOptions +
        listOf("@$argumentFile", LanguageToolChildProcessServer::class.java.name)
    }

    // Writes the class path to an argument file for the Java executable, and
    // returns its path. On the command line, the class path with all its JAR
    // files can be longer than Windows allows for a command. The file is deleted
    // after the first answer of the process, or when this process exits.
    internal fun createClassPathArgumentFile(classPath: String): Path {
      val path: Path = Files.createTempFile("ltex-ls-plus-", ".args")
      path.toFile().deleteOnExit()
      val quotedClassPath: String = classPath.replace("\\", "\\\\").replace("\"", "\\\"")
      // The Java executable reads the file in the encoding of the operating system.
      val charset: Charset =
        System.getProperty("native.encoding")?.let { Charset.forName(it) }
          ?: Charset.defaultCharset()
      Files.writeString(path, "-cp\n\"$quotedClassPath\"\n", charset)
      return path
    }
  }
}
