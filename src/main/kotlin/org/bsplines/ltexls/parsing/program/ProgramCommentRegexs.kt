/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing.program

data class ProgramCommentRegexs(
  val blockCommentStartRegexString: String?,
  val blockCommentEndRegexString: String?,
  val lineCommentRegexString: String?,
) {
  // The repetitions over the text of a comment are possessive (*+, ++), which
  // java.util.regex runs as a loop. A greedy or lazy repetition of a group
  // takes one level of recursion per repetition, so a block comment of a few
  // kilobytes, or a thousand consecutive line comments, overflowed the stack.
  // A possessive repetition never gives back what it matched, so the text of a
  // block comment stops before a space or tab that precedes the end of the
  // comment, which the lazy repetition used to reach by matching as little as
  // possible.
  val commentBlockRegex: Regex =
    run {
      val builder = StringBuilder()

      if ((this.blockCommentStartRegexString != null) &&
        (this.blockCommentEndRegexString != null)
      ) {
        if (builder.isNotEmpty()) builder.append("|")
        builder.append(
          "^[ \t]*" + this.blockCommentStartRegexString +
            "(?:[ \t]|$)(?<blockComment>(?:(?![ \t](?:" + this.blockCommentEndRegexString +
            ")|(?:" + this.blockCommentEndRegexString + ")).|\r?\n)*+)(?:[ \t]|^)" +
            this.blockCommentEndRegexString + "[ \t]*$",
        )
      }

      if (this.lineCommentRegexString != null) {
        if (builder.isNotEmpty()) builder.append("|")
        builder.append(
          "(?<lineComment>(?:^[ \t]*" + this.lineCommentRegexString +
            "(?:[ \t].*?)?$(?:\r?\n)?)++)",
        )
      }

      Regex(builder.toString(), RegexOption.MULTILINE)
    }

  val magicCommentRegex: Regex =
    run {
      val builder = StringBuilder()

      if ((this.blockCommentStartRegexString != null) &&
        (this.blockCommentEndRegexString != null)
      ) {
        if (builder.isNotEmpty()) builder.append("|")
        builder.append(
          "^[ \t]*" + this.blockCommentStartRegexString +
            "[ \t]*(?i)ltex(?-i):(.*?)[ \t]*" + this.blockCommentEndRegexString + "[ \t]*$",
        )
      }

      if (this.lineCommentRegexString != null) {
        if (builder.isNotEmpty()) builder.append("|")
        builder.append(
          "^[ \t]*" + this.lineCommentRegexString + "[ \t]*(?i)ltex(?-i):(.*?)[ \t]*$",
        )
      }

      Regex(builder.toString(), RegexOption.MULTILINE)
    }

  companion object {
    private val CACHE_MAP: MutableMap<String, ProgramCommentRegexs> = HashMap()

    @Suppress("ComplexMethod", "LongMethod")
    fun fromCodeLanguageId(codeLanguageId: String): ProgramCommentRegexs {
      val regexs: ProgramCommentRegexs? = CACHE_MAP[codeLanguageId]
      if (regexs != null) return regexs

      var blockCommentStartRegexString: String? = null
      var blockCommentEndRegexString: String? = null
      val lineCommentRegexString: String?

      when (codeLanguageId) {
        "rust" -> {
          blockCommentStartRegexString = "/\\*\\*?"
          blockCommentEndRegexString = "\\*\\*?/"
          lineCommentRegexString = "//[/!]?"
        }

        "c", "cpp", "csharp", "cs", "dart", "fsharp", "go", "groovy", "java", "javascript",
        "javascriptreact", "kotlin", "php", "scala", "swift", "typescript",
        "typescriptreact", "verilog",
        -> {
          blockCommentStartRegexString = "/\\*\\*?"
          blockCommentEndRegexString = "\\*\\*?/"
          lineCommentRegexString = "///?"
        }

        "elixir", "python" -> {
          blockCommentStartRegexString = "\"\"\""
          blockCommentEndRegexString = "\"\"\""
          lineCommentRegexString = "##?"
        }

        "powershell", "ps1" -> {
          blockCommentStartRegexString = "<#"
          blockCommentEndRegexString = "#>"
          lineCommentRegexString = "##?"
        }

        "coffeescript", "coffee", "julia", "perl", "perl6", "puppet", "r", "ruby", "shellscript",
        "sh", "bash",
        -> {
          lineCommentRegexString = "##?"
        }

        "lua" -> {
          blockCommentStartRegexString = "--\\[\\["
          blockCommentEndRegexString = "\\]\\]"
          lineCommentRegexString = "---?"
        }

        "elm", "haskell" -> {
          blockCommentStartRegexString = "\\{-"
          blockCommentEndRegexString = "-\\}"
          lineCommentRegexString = "---?"
        }

        "sql" -> {
          lineCommentRegexString = "---?"
        }

        // Emacs Lisp ("elisp"/"emacs-lisp") is intentionally absent: it is
        // handled structurally by ElispAnnotatedTextBuilder/ElispFragmentizer
        // (a real s-expression scanner), not by this line-comment regex.
        "clojure", "lisp" -> {
          lineCommentRegexString = ";;?"
        }

        "matlab" -> {
          blockCommentStartRegexString = "%\\{"
          blockCommentEndRegexString = "%\\}"
          lineCommentRegexString = "%%?"
        }

        "erlang" -> {
          lineCommentRegexString = "%%?"
        }

        "fortran-modern", "fortran" -> {
          lineCommentRegexString = "c"
        }

        "vb" -> {
          lineCommentRegexString = "''?"
        }

        else -> {
          blockCommentStartRegexString = null
          blockCommentEndRegexString = null
          lineCommentRegexString = null
        }
      }

      val programCommentRegexs =
        ProgramCommentRegexs(
          blockCommentStartRegexString,
          blockCommentEndRegexString,
          lineCommentRegexString,
        )
      CACHE_MAP[codeLanguageId] = programCommentRegexs
      return programCommentRegexs
    }

    fun isSupportedCodeLanguageId(codeLanguageId: String): Boolean {
      val regexs: ProgramCommentRegexs = fromCodeLanguageId(codeLanguageId)
      return (
        (regexs.blockCommentStartRegexString != null) ||
          (regexs.blockCommentEndRegexString != null) ||
          (regexs.lineCommentRegexString != null)
      )
    }
  }
}
