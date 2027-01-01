/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.server

import org.apache.commons.text.StringEscapeUtils
import org.bsplines.ltexls.languagetool.LanguageToolChildProcess
import org.bsplines.ltexls.languagetool.LanguageToolChildProcessException
import org.bsplines.ltexls.languagetool.LanguageToolChildProcessInterface
import org.bsplines.ltexls.languagetool.LanguageToolHttpInterface
import org.bsplines.ltexls.languagetool.LanguageToolHttpServerRejectedException
import org.bsplines.ltexls.languagetool.LanguageToolHttpServerUnansweredException
import org.bsplines.ltexls.languagetool.LanguageToolHttpServerUnreachableException
import org.bsplines.ltexls.languagetool.LanguageToolInterface
import org.bsplines.ltexls.languagetool.LanguageToolRuleMatch
import org.bsplines.ltexls.languagetool.RuleIdPattern
import org.bsplines.ltexls.languagetool.detectLanguageShortCodeLocally
import org.bsplines.ltexls.parsing.AnnotatedTextFragment
import org.bsplines.ltexls.parsing.AnnotatedTextSlicer
import org.bsplines.ltexls.parsing.CacheStats
import org.bsplines.ltexls.parsing.CachedFragment
import org.bsplines.ltexls.parsing.CodeAnnotatedTextBuilder
import org.bsplines.ltexls.parsing.CodeFragment
import org.bsplines.ltexls.parsing.CodeFragmentizer
import org.bsplines.ltexls.parsing.FragmentCache
import org.bsplines.ltexls.parsing.FragmentCacheKey
import org.bsplines.ltexls.parsing.plaintext.PlaintextAnnotatedTextBuilder
import org.bsplines.ltexls.parsing.program.ProgramCommentRegexs
import org.bsplines.ltexls.settings.HiddenFalsePositive
import org.bsplines.ltexls.settings.Settings
import org.bsplines.ltexls.settings.SettingsManager
import org.bsplines.ltexls.tools.I18n
import org.bsplines.ltexls.tools.Logging
import org.bsplines.ltexls.tools.Tools
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.languagetool.markup.AnnotatedText
import org.languagetool.markup.AnnotatedTextBuilder
import org.languagetool.markup.TextPart
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.logging.Level

@Suppress("TooManyFunctions", "LargeClass")
class DocumentChecker(
  val settingsManager: SettingsManager,
  // Reuses per-fragment results across edits via the fragment cache. The
  // default keeps the many test call sites (which construct DocumentChecker with
  // only a SettingsManager) working with a private cache each. The server passes
  // its shared, swept instance.
  val fragmentCache: FragmentCache = FragmentCache(),
  // Asks the operating system for a route to the HTTP server, and returns the
  // failure when there is none. Tests pass a function that returns a failure,
  // to stand in for a laptop that is offline when the server is a real one.
  private val findRouteFailure: () -> LanguageToolHttpServerUnreachableException? = {
    findRouteFailure(settingsManager)
  },
  // Shows an error message to the user. The server passes one that sends
  // window/showMessage to the client.
  private val showErrorMessage: (String) -> Unit = {},
  // Starts the second process that checks with the bundled LanguageTool while
  // the HTTP server cannot be reached (ltex.languageToolHttpServerOfflineFallback).
  // The server passes LanguageToolChildProcess.start. Without it, the bundled
  // LanguageTool is loaded in this process, where its memory cannot be released.
  private val startOfflineFallbackProcess: (() -> LanguageToolChildProcess)? = null,
) {
  var lastCheckedDocument: LtexTextDocumentItem? = null
    private set

  // Backs ltex.languageToolHttpServerOfflineFallback. A separate SettingsManager
  // keeps the bundled LanguageTool's interfaces apart from the HTTP ones, so
  // switching between the two does not reinitialize either. Created on the first
  // connection failure, so users who are never offline do not load it.
  private var offlineFallbackSettingsManager: SettingsManager? = null

  // The second process in which offlineFallbackSettingsManager creates the
  // bundled LanguageTool. Null before the first fallback, after the process was
  // stopped, and when the bundled LanguageTool is loaded in this process.
  private var offlineFallbackProcess: LanguageToolChildProcess? = null

  // Set when the second process could not be started or failed. The bundled
  // LanguageTool is then loaded in this process, for the rest of the session.
  private var offlineFallbackProcessFailed = false

  // When the HTTP server first answered after a fallback, from System.nanoTime.
  // Null while the fallback is in use. The second process is stopped once this
  // is long enough ago; see stopOfflineFallbackProcessIfOnlineFor.
  private var onlineAgainSinceNanos: Long? = null

  // When a check last used the fallback, from System.nanoTime. The second
  // process is stopped once this is long enough ago, with or without an answer
  // of the HTTP server; see stopOfflineFallbackProcessIfUnusedFor.
  private var offlineFallbackLastUsedNanos: Long = 0

  // Guards the five fields above: the check uses them on its thread, and the
  // server stops the second process on another.
  private val offlineFallbackLock = Any()

  // True from the first check that used the fallback until the HTTP server
  // answers again. Used to log the switch once in each direction.
  private var offlineFallbackActive = false

  // The backend that answered the last request, so that its matches are cached
  // under that backend's key; see getCacheKey.
  private var lastRequestBackend: Backend = Backend.Configured

  // Set for a check while the laptop has no route to the HTTP server; the route
  // is checked once at the start of each check. The text is then converted
  // for the bundled LanguageTool (with Premium, German gets a different
  // placeholder; see DummyGenerator) and checked by it, or the failure is
  // logged, without sending a request.
  private var routeFailure: LanguageToolHttpServerUnreachableException? = null

  // Set for the rest of a check once the HTTP server rejected a request with a
  // status other than 413, such as 403 for a wrong API key: the other requests
  // of the check would be rejected too, so they are not sent.
  private var isCheckStopped = false

  // Whether the HTTP server answered, or did not answer, a request of this check.
  private var hasAnsweredRequest = false
  private var hasUnansweredRequest = false

  // The addresses of the HTTP servers for which the user has been shown that the
  // server gave no answer. An address is removed after a check in which the server
  // answered every request. A laptop is often offline, and a document is checked
  // after every change, so the message is shown once, for all documents.
  private val serversShownWithoutAnswer: MutableSet<String> = HashSet()

  // The errors of the last check, each of which left text unchecked. Contains
  // the paragraphs that were rejected as too long and come from the cache.
  var checkErrors: List<CheckError> = emptyList()
    private set

  private fun fragmentizeDocument(
    document: LtexTextDocumentItem,
    range: Range? = null,
  ): List<CodeFragment> {
    val codeFragmentizer: CodeFragmentizer = CodeFragmentizer.create(document.languageId)
    var code: String = document.text

    if (range != null) {
      code =
        code.substring(
          document.convertPosition(range.start),
          document.convertPosition(range.end),
        )
    }

    return codeFragmentizer.fragmentize(code, this.settingsManager.settings)
  }

  private fun buildAnnotatedTextFragment(
    codeFragment: CodeFragment,
    document: LtexTextDocumentItem,
    rangeStartPos: Int?,
  ): AnnotatedTextFragment {
    if (shouldSkipCheck(codeFragment.codeLanguageId, codeFragment.settings, rangeStartPos)) {
      // Fragment will be skipped at the check phase (e.g., region after
      // "# ltex: enabled=false"). Skip parsing too — running the
      // CodeAnnotatedTextBuilder over a large disabled region is pure
      // overhead, and on big files (>100KB) it dominates request latency.
      return AnnotatedTextFragment(AnnotatedTextBuilder().build(), codeFragment, document)
    }

    val hasRange: Boolean = (rangeStartPos != null)
    val codeLanguageId: String = codeFragment.codeLanguageId
    // Languages whose builder extracts comments/docstrings from source: a
    // sub-range of such a document is bare prose, so it is checked as plaintext.
    // Emacs Lisp belongs here too but is no longer in the ProgramCommentRegexs
    // table, so it is matched explicitly.
    val extractsCommentsFromSource: Boolean =
      ProgramCommentRegexs.isSupportedCodeLanguageId(codeLanguageId) ||
        (codeLanguageId == "elisp") || (codeLanguageId == "emacs-lisp")
    val builder: CodeAnnotatedTextBuilder =
      if (hasRange && extractsCommentsFromSource) {
        PlaintextAnnotatedTextBuilder(codeLanguageId)
      } else {
        CodeAnnotatedTextBuilder.create(codeLanguageId)
      }

    builder.setSettings(
      if (this.routeFailure != null) {
        codeFragment.settings.copy(_languageToolHttpServerUri = "")
      } else {
        codeFragment.settings
      },
    )
    builder.addCode(codeFragment.code)
    val annotatedText: AnnotatedText = builder.build()
    return AnnotatedTextFragment(
      annotatedText,
      codeFragment,
      document,
      builder.additionalDictionary,
      builder.labels,
    )
  }

  private fun checkAnnotatedTextFragments(
    annotatedTextFragments: List<AnnotatedTextFragment>,
    rangeStartPos: Int? = null,
  ): List<LanguageToolRuleMatch> {
    val matches = ArrayList<LanguageToolRuleMatch>()

    for (annotatedTextFragment: AnnotatedTextFragment in annotatedTextFragments) {
      val relativeMatches: List<LanguageToolRuleMatch> =
        checkAnnotatedTextFragmentRelative(annotatedTextFragment, rangeStartPos).matches
      matches.addAll(
        shiftMatchesToAbsolute(relativeMatches, annotatedTextFragment.codeFragment, rangeStartPos),
      )
    }

    return matches
  }

  // Re-projects fragment-relative match offsets to absolute document offsets.
  // Applied identically to freshly computed and cached matches, so a fragment
  // whose result was cached but whose position shifted (text inserted above it)
  // still lands at the correct absolute offset.
  private fun shiftMatchesToAbsolute(
    relativeMatches: List<LanguageToolRuleMatch>,
    codeFragment: CodeFragment,
    rangeStartPos: Int?,
  ): List<LanguageToolRuleMatch> {
    val offset: Int = codeFragment.fromPos + (rangeStartPos ?: 0)
    return relativeMatches.map {
      it.copy(fromPos = it.fromPos + offset, toPos = it.toPos + offset)
    }
  }

  // Returns matches with FRAGMENT-RELATIVE offsets (ignored matches already
  // removed). Callers apply shiftMatchesToAbsolute. For ltex.language="auto"
  // this resolves and writes codeFragment.languageShortCode as a side effect.
  // When the LanguageTool HTTP server rejected the check, the rejection is
  // logged and shown to the user, and the result says so.
  @Suppress("TooGenericExceptionCaught")
  private fun checkAnnotatedTextFragmentRelative(
    annotatedTextFragment: AnnotatedTextFragment,
    rangeStartPos: Int? = null,
  ): FragmentCheck {
    val codeFragment: CodeFragment = annotatedTextFragment.codeFragment
    var settings: Settings = codeFragment.settings
    this.lastRequestBackend = Backend.Configured

    val codeLanguageId: String = codeFragment.codeLanguageId
    if (shouldSkipCheck(codeLanguageId, settings, rangeStartPos)) {
      Logging.LOGGER.fine(I18n.format("skippingTextCheckAsLtexHasBeenDisabled", codeLanguageId))
      return FragmentCheck.Checked(emptyList())
    }
    if (this.isCheckStopped) return FragmentCheck.Skipped

    // On the HTTP path we let "auto" propagate to the server, which has a better
    // (ngram/fasttext) detector and honours preferredVariants. LanguageToolHttpInterface
    // back-fills codeFragment.languageShortCode from the response. Only the Java backend
    // needs local resolution, because LT does not support language=auto in-process.
    if (settings.languageShortCode == "auto" && settings.languageToolHttpServerUri.isEmpty()) {
      settings = detectLanguageLocally(annotatedTextFragment, settings)
    }

    this.settingsManager.settings = settings

    val languageToolInterface: LanguageToolInterface =
      this.settingsManager.languageToolInterface ?: run {
        Logging.LOGGER.warning(
          I18n.format("skippingTextCheckAsLanguageToolHasNotBeenInitialized"),
        )
        return FragmentCheck.Checked(emptyList())
      }

    if (settings.allDictionaries.values.any { it.contains("BsPlInEs") }) {
      languageToolInterface.enableEasterEgg()
    }

    // The labels (text inside formulas) are checked in the same request,
    // appended after the text; their matches are mapped back to the formulas.
    val checkedFragment: AnnotatedTextFragment = annotatedTextFragment.withLabelsAppended()
    logTextToBeChecked(checkedFragment.annotatedText, settings)

    val beforeCheckingInstant: Instant = Instant.now()
    val matches: ArrayList<LanguageToolRuleMatch> =
      try {
        mapAppendedLabelMatches(
          checkWithBackend(languageToolInterface, checkedFragment, settings),
          annotatedTextFragment,
          settings,
        )
      } catch (e: RuntimeException) {
        return reportFailedRequest(e, annotatedTextFragment, rangeStartPos)
      }

    if (Logging.LOGGER.isLoggable(Level.FINER)) {
      Logging.LOGGER.finer(
        I18n.format(
          "checkingDone",
          Duration.between(beforeCheckingInstant, Instant.now()).toMillis(),
        ),
      )
    }

    Logging.LOGGER.fine(
      if (matches.size == 1) {
        I18n.format("obtainedRuleMatch")
      } else {
        I18n.format("obtainedRuleMatches", matches.size)
      },
    )
    removeIgnoredMatches(matches, annotatedTextFragment)

    return FragmentCheck.Checked(matches)
  }

  // Whether ltex.labels.disabledRules drops a match: it lies in a label of a
  // formula, not of a footnote, and its rule is listed there. Spelling is
  // always checked in labels, except for the rules that ask for a capital or a
  // small letter.
  private fun isDisabledInLabel(
    match: LanguageToolRuleMatch,
    annotatedTextFragment: AnnotatedTextFragment,
    settings: Settings,
  ): Boolean {
    val isSpelling: Boolean = match.isUnknownWordRule() && !match.isCapitalizationRule()
    return annotatedTextFragment.isInAppendedLabelWithLabelRules(match.fromPos) &&
      !isSpelling &&
      RuleIdPattern.matchesAny(settings.labelsDisabledRules, match.ruleId)
  }

  // Reports a request that failed, and returns the result for its text.
  private fun reportFailedRequest(
    e: RuntimeException,
    annotatedTextFragment: AnnotatedTextFragment,
    rangeStartPos: Int?,
  ): FragmentCheck =
    when (e) {
      is LanguageToolHttpServerRejectedException -> {
        reportRejection(e, annotatedTextFragment, rangeStartPos)
        FragmentCheck.Rejected(e.statusCode, e.message.orEmpty())
      }

      is LanguageToolHttpServerUnansweredException -> {
        reportMissingAnswer(e)
        FragmentCheck.Unanswered
      }

      else -> {
        Tools.rethrowCancellationException(e)
        Logging.LOGGER.severe(I18n.format("languageToolFailed", e))
        FragmentCheck.Checked(emptyList())
      }
    }

  // Logs a rejected request and shows it to the user, unless ltex.errorReporting
  // asks for a diagnostic, which is made from checkErrors. A request rejected as
  // too long (413) names the lines of its text, and the other requests of the
  // check are still sent. After any other status, the check stops.
  private fun reportRejection(
    e: LanguageToolHttpServerRejectedException,
    annotatedTextFragment: AnnotatedTextFragment,
    rangeStartPos: Int?,
  ) {
    val isTooLong: Boolean =
      (e.statusCode == LanguageToolHttpServerRejectedException.STATUS_CODE_TOO_LONG)
    val checkError: CheckError =
      if (isTooLong) {
        createTooLongError(e.message.orEmpty(), annotatedTextFragment, rangeStartPos)
      } else {
        CheckError(e.message.orEmpty())
      }
    if (!isTooLong) this.isCheckStopped = true

    this.checkErrors += checkError
    Logging.LOGGER.severe(checkError.message)

    if (this.settingsManager.settings.errorReporting == Settings.ErrorReporting.Message) {
      this.showErrorMessage(checkError.message)
    }
  }

  // Logs a request that got no answer from the HTTP server and tells the user, with
  // a message (see serversShownWithoutAnswer) or a diagnostic (see checkErrors). Several
  // requests of a check without an answer have one cause, so they are one error.
  private fun reportMissingAnswer(e: LanguageToolHttpServerUnansweredException) {
    val message: String = e.message.orEmpty()
    Logging.LOGGER.severe(message + " " + I18n.format(e.reason))
    if (!this.hasUnansweredRequest) this.checkErrors += CheckError(message)
    this.hasUnansweredRequest = true

    val settings: Settings = this.settingsManager.settings

    if (
      (settings.errorReporting == Settings.ErrorReporting.Message) &&
      this.serversShownWithoutAnswer.add(settings.languageToolHttpServerUri)
    ) {
      this.showErrorMessage(message)
    }
  }

  // The error for a text rejected as too long: the message names its lines, and
  // the position is the start of the text.
  private fun createTooLongError(
    rejectionMessage: String,
    annotatedTextFragment: AnnotatedTextFragment,
    rangeStartPos: Int?,
  ): CheckError {
    val codeFragment: CodeFragment = annotatedTextFragment.codeFragment
    val fromPos: Int = codeFragment.fromPos + (rangeStartPos ?: 0)
    val toPos: Int = fromPos + codeFragment.code.trimEnd().length
    val fromPosition: Position = annotatedTextFragment.document.convertPosition(fromPos)
    val fromLine: Int = fromPosition.line + 1
    val toLine: Int = annotatedTextFragment.document.convertPosition(toPos).line + 1
    val message: String =
      if (fromLine == toLine) {
        I18n.format("languageToolHttpServerRejectedCheckAtLine", rejectionMessage, fromLine)
      } else {
        I18n.format(
          "languageToolHttpServerRejectedCheckAtLines",
          rejectionMessage,
          fromLine,
          toLine,
        )
      }
    return CheckError(message, fromPosition)
  }

  // Maps the matches of a check with the labels appended back to the fragment:
  // a match in a label moves to its formula or footnote, and one that
  // isDisabledInLabel is dropped.
  private fun mapAppendedLabelMatches(
    matches: List<LanguageToolRuleMatch>,
    annotatedTextFragment: AnnotatedTextFragment,
    settings: Settings,
  ): ArrayList<LanguageToolRuleMatch> =
    matches.mapNotNullTo(ArrayList()) { match: LanguageToolRuleMatch ->
      if (isDisabledInLabel(match, annotatedTextFragment, settings)) {
        null
      } else {
        annotatedTextFragment.mapAppendedRange(match.fromPos, match.toPos)?.let {
          match.copy(fromPos = it.first, toPos = it.second)
        }
      }
    }

  // Resolves ltex.language="auto" with the bundled detector, writes the result to
  // the fragment and returns settings for that language.
  private fun detectLanguageLocally(
    annotatedTextFragment: AnnotatedTextFragment,
    settings: Settings,
  ): Settings {
    val detectedCode: String =
      detectLanguageShortCodeLocally(annotatedTextFragment.annotatedText.plainText) ?: "en-US"
    // SimpleLanguageIdentifier only returns bare codes (e.g. "en"); promote to the
    // first matching ltex.preferredVariants entry so LT's variant-specific spell-check
    // dictionary is activated rather than silently skipped.
    val languageShortCode: String =
      Settings.promoteToPreferredVariant(detectedCode, settings.preferredVariants)
    annotatedTextFragment.codeFragment.languageShortCode = languageShortCode
    return settings.copy(_languageShortCode = languageShortCode)
  }

  // Checks with the configured backend. If that is an HTTP server that cannot be
  // reached, either checks with the bundled LanguageTool
  // (ltex.languageToolHttpServerOfflineFallback) or throws
  // LanguageToolHttpServerUnansweredException.
  private fun checkWithBackend(
    languageToolInterface: LanguageToolInterface,
    annotatedTextFragment: AnnotatedTextFragment,
    settings: Settings,
  ): List<LanguageToolRuleMatch> {
    if (settings.languageToolHttpServerUri.isEmpty()) {
      return languageToolInterface.check(annotatedTextFragment)
    }

    val routeFailure: LanguageToolHttpServerUnreachableException? = this.routeFailure
    if (routeFailure != null) {
      return checkWhenUnreachable(annotatedTextFragment, settings, routeFailure)
    }

    val matches: List<LanguageToolRuleMatch> =
      try {
        languageToolInterface.check(annotatedTextFragment)
      } catch (e: LanguageToolHttpServerUnreachableException) {
        return checkWhenUnreachable(annotatedTextFragment, settings, e)
      }

    this.hasAnsweredRequest = true

    if (this.offlineFallbackActive) {
      this.offlineFallbackActive = false
      synchronized(this.offlineFallbackLock) { this.onlineAgainSinceNanos = System.nanoTime() }
      Logging.LOGGER.info(
        I18n.format("languageToolHttpServerReachableAgain", settings.languageToolHttpServerUri),
      )
    }

    return matches
  }

  private fun checkWhenUnreachable(
    annotatedTextFragment: AnnotatedTextFragment,
    settings: Settings,
    e: LanguageToolHttpServerUnreachableException,
  ): List<LanguageToolRuleMatch> {
    if (!settings.languageToolHttpServerOfflineFallback) {
      throw LanguageToolHttpServerUnansweredException(
        I18n.format(
          "languageToolHttpServerUnreachable",
          URI.create(settings.languageToolHttpServerUri).authority,
        ),
        e.reason,
      )
    }

    return checkWithOfflineFallback(annotatedTextFragment, settings, e)
  }

  private fun checkWithOfflineFallback(
    annotatedTextFragment: AnnotatedTextFragment,
    settings: Settings,
    e: LanguageToolHttpServerUnreachableException,
  ): List<LanguageToolRuleMatch> {
    this.lastRequestBackend = Backend.OfflineFallback

    if (!this.offlineFallbackActive) {
      this.offlineFallbackActive = true
      Logging.LOGGER.warning(
        I18n.format(
          "languageToolHttpServerUnreachableCheckingLocally",
          e.reason,
          settings.languageToolHttpServerUri,
        ),
      )
    }

    var localSettings: Settings = settings.copy(_languageToolHttpServerUri = "")

    if (settings.languageShortCode == "auto") {
      localSettings = detectLanguageLocally(annotatedTextFragment, localSettings)
    }

    synchronized(this.offlineFallbackLock) {
      this.onlineAgainSinceNanos = null
      this.offlineFallbackLastUsedNanos = System.nanoTime()

      return try {
        checkWithBundledLanguageTool(annotatedTextFragment, localSettings)
      } catch (e: LanguageToolChildProcessException) {
        Logging.LOGGER.warning(I18n.format("offlineFallbackProcessFailed", e.message))
        stopOfflineFallbackProcess()
        this.offlineFallbackProcessFailed = true
        checkWithBundledLanguageTool(annotatedTextFragment, localSettings)
      }
    }
  }

  private fun checkWithBundledLanguageTool(
    annotatedTextFragment: AnnotatedTextFragment,
    localSettings: Settings,
  ): List<LanguageToolRuleMatch> {
    val settingsManager: SettingsManager =
      this.offlineFallbackSettingsManager
        ?: createOfflineFallbackSettingsManager().also { this.offlineFallbackSettingsManager = it }
    settingsManager.settings = localSettings

    val languageToolInterface: LanguageToolInterface =
      settingsManager.languageToolInterface ?: run {
        Logging.LOGGER.warning(
          I18n.format("skippingTextCheckAsLanguageToolHasNotBeenInitialized"),
        )
        return emptyList()
      }

    return languageToolInterface.check(annotatedTextFragment)
  }

  // Creates the SettingsManager of the offline fallback. Its bundled LanguageTool
  // is created in a second process if the server passed a function that starts
  // one, and in this process otherwise or after the second process failed.
  private fun createOfflineFallbackSettingsManager(): SettingsManager {
    val start: (() -> LanguageToolChildProcess)? = this.startOfflineFallbackProcess
    if ((start == null) || this.offlineFallbackProcessFailed) return SettingsManager()

    val process: LanguageToolChildProcess = start()
    this.offlineFallbackProcess = process
    Logging.LOGGER.info(I18n.format("offlineFallbackProcessStarted", process.pid))

    return SettingsManager(
      createBundledLanguageTool = { language: String, motherTongue: String, cacheSize: Long ->
        LanguageToolChildProcessInterface(process, language, motherTongue, cacheSize)
      },
    )
  }

  // Whether the second process of the offline fallback runs.
  val isOfflineFallbackProcessRunning: Boolean
    get() = synchronized(this.offlineFallbackLock) { this.offlineFallbackProcess != null }

  // Stops the second process of the offline fallback if the HTTP server first
  // answered again at least the given time ago, and no check has used the
  // fallback since. The server calls this once a minute.
  fun stopOfflineFallbackProcessIfOnlineFor(milliseconds: Long) {
    synchronized(this.offlineFallbackLock) {
      val onlineAgainSinceNanos: Long = this.onlineAgainSinceNanos ?: return
      if (this.offlineFallbackProcess == null) return
      val onlineNanos: Long = System.nanoTime() - onlineAgainSinceNanos
      if (onlineNanos < TimeUnit.MILLISECONDS.toNanos(milliseconds)) return

      stopOfflineFallbackProcess()
      Logging.LOGGER.info(
        I18n.format(
          "offlineFallbackProcessStopped",
          TimeUnit.MILLISECONDS.toMinutes(milliseconds),
        ),
      )
    }
  }

  // Stops the second process of the offline fallback if no check has used the
  // fallback for the given time, such as when the user stopped writing while
  // the HTTP server cannot be reached. The server calls this once a minute.
  fun stopOfflineFallbackProcessIfUnusedFor(milliseconds: Long) {
    synchronized(this.offlineFallbackLock) {
      if (this.offlineFallbackProcess == null) return
      val unusedNanos: Long = System.nanoTime() - this.offlineFallbackLastUsedNanos
      if (unusedNanos < TimeUnit.MILLISECONDS.toNanos(milliseconds)) return

      stopOfflineFallbackProcess()
      Logging.LOGGER.info(
        I18n.format(
          "offlineFallbackProcessStoppedAsUnused",
          TimeUnit.MILLISECONDS.toMinutes(milliseconds),
        ),
      )
    }
  }

  // Stops the second process of the offline fallback, if there is one. The next
  // fallback starts a new one.
  fun stopOfflineFallbackProcess() {
    synchronized(this.offlineFallbackLock) {
      val process: LanguageToolChildProcess = this.offlineFallbackProcess ?: return
      process.stop()
      this.offlineFallbackProcess = null
      this.offlineFallbackSettingsManager = null
    }
  }

  private fun logTextToBeChecked(
    annotatedText: AnnotatedText,
    settings: Settings,
  ) {
    if (Logging.LOGGER.isLoggable(Level.FINER)) {
      Logging.LOGGER.finer(
        I18n.format(
          "checkingText",
          settings.languageShortCode,
          StringEscapeUtils.escapeJava(annotatedText.plainText),
          "",
        ),
      )

      if (Logging.LOGGER.isLoggable(Level.FINEST)) {
        val builder = StringBuilder()

        for (textPart: TextPart in annotatedText.parts) {
          builder.append(if (builder.isEmpty()) "annotatedTextParts = [" else ", ")
          builder.append(textPart.type.toString())
          builder.append("(\"")
          builder.append(StringEscapeUtils.escapeJava(textPart.part))
          builder.append("\")")
        }

        builder.append("]")
        Logging.LOGGER.finest(builder.toString())
      }
    } else if (Logging.LOGGER.isLoggable(Level.FINE)) {
      var logText: String = annotatedText.plainText
      var postfix = ""

      if (logText.length > MAX_LOG_TEXT_LENGTH) {
        logText = logText.substring(0, MAX_LOG_TEXT_LENGTH)
        postfix = I18n.format("truncatedPostfix", MAX_LOG_TEXT_LENGTH)
      }

      Logging.LOGGER.fine(
        I18n.format(
          "checkingText",
          settings.languageShortCode,
          StringEscapeUtils.escapeJava(logText),
          postfix,
        ),
      )
    }
  }

  private fun searchMatchInHiddenFalsePositives(
    ruleId: String,
    sentence: String,
    hiddenFalsePositives: Set<HiddenFalsePositive>,
  ): Boolean {
    for (pair: HiddenFalsePositive in hiddenFalsePositives) {
      if (pair.ruleId == ruleId) {
        if (pair.sentenceRegex.find(sentence) != null) return true
      }
    }

    return false
  }

  private fun removeIgnoredMatches(
    matches: MutableList<LanguageToolRuleMatch>,
    annotatedTextFragment: AnnotatedTextFragment,
  ) {
    val settings: Settings = this.settingsManager.settings
    // Look up hiddenFalsePositives by the *fragment's* detected language rather than
    // settings.languageShortCode. On the auto+HTTP path the latter stays at the literal
    // "auto", so a settings.hiddenFalsePositives lookup would always miss the user's
    // per-language entries. The fragment carries the variant the server back-filled.
    val fragmentLanguage: String = annotatedTextFragment.codeFragment.languageShortCode
    val hiddenFalsePositives: MutableSet<HiddenFalsePositive> =
      (settings.allHiddenFalsePositives[fragmentLanguage] ?: emptySet()).toMutableSet()
    hiddenFalsePositives.add(
      HiddenFalsePositive("MORFOLOGIK_RULE_NL_NL", "(?:Dummy|Dummy's)\\+[0-9]+-\\w+"),
    )

    if (matches.isEmpty()) return

    val ignoreMatches = ArrayList<LanguageToolRuleMatch>()

    for (match: LanguageToolRuleMatch in matches) {
      val ruleId: String? = match.ruleId
      val sentence: String? = match.sentence?.trim()
      if ((ruleId == null) || (sentence == null)) continue

      if (searchMatchInHiddenFalsePositives(ruleId, sentence, hiddenFalsePositives)) {
        Logging.LOGGER.fine(I18n.format("hidingFalsePositive", ruleId, sentence))
        ignoreMatches.add(match)
      }
    }

    if (ignoreMatches.isNotEmpty()) {
      Logging.LOGGER.fine(
        if (ignoreMatches.size == 1) {
          I18n.format("hidFalsePositive")
        } else {
          I18n.format("hidFalsePositives", ignoreMatches.size)
        },
      )
      for (match: LanguageToolRuleMatch in ignoreMatches) matches.remove(match)
    }
  }

  fun check(
    document: LtexTextDocumentItem,
    range: Range? = null,
  ): Pair<List<LanguageToolRuleMatch>, List<AnnotatedTextFragment>> {
    this.lastCheckedDocument = document
    val originalSettings: Settings = this.settingsManager.settings
    this.routeFailure =
      if (originalSettings.languageToolHttpServerUri.isNotEmpty()) this.findRouteFailure() else null
    this.isCheckStopped = false
    this.checkErrors = emptyList()
    this.hasAnsweredRequest = false
    this.hasUnansweredRequest = false
    val rangeStartPos: Int? = if (range != null) document.convertPosition(range.start) else null

    try {
      val codeFragments: List<CodeFragment> = fragmentizeDocument(document, range)

      // Only the full-document path (no range) uses the paragraph machinery
      // (slicing + per-request batching, and the result cache on top). The range
      // path (code-action partial checks) is already small and stays simple.
      // paragraphCacheEnabled gates only the cache get/put, not the slicing or
      // maxRequestSize batching, which always apply on this path.
      if (rangeStartPos == null) return checkCodeFragmentsWithCache(codeFragments, document)

      val annotatedTextFragments: List<AnnotatedTextFragment> =
        codeFragments.map { buildAnnotatedTextFragment(it, document, rangeStartPos) }
      val matches: List<LanguageToolRuleMatch> =
        checkAnnotatedTextFragments(annotatedTextFragments, rangeStartPos)
      return Pair(matches, annotatedTextFragments)
    } finally {
      this.settingsManager.settings = originalSettings

      if (this.hasAnsweredRequest && !this.hasUnansweredRequest) {
        this.serversShownWithoutAnswer.remove(originalSettings.languageToolHttpServerUri)
      }
    }
  }

  // Full-document check with per-paragraph result reuse. Each language region is
  // built once (the build understands the markup), then sliced into paragraphs by
  // AnnotatedTextSlicer. The cache is keyed per paragraph on its source substring
  // + settings (not its position), so a paragraph that merely shifted is still a
  // hit and skips the LanguageTool call.
  //
  // The cache UNIT (paragraph) is decoupled from the request UNIT: contiguous
  // cache misses are batched into one LanguageTool request (up to maxRequestSize
  // plain-text chars), and the returned matches are split back per paragraph. So
  // a fresh open sends a single request (every paragraph misses → one run) while
  // an edit re-checks just the changed paragraph — never a flood of tiny requests.
  private fun checkCodeFragmentsWithCache(
    codeFragments: List<CodeFragment>,
    document: LtexTextDocumentItem,
  ): Pair<List<LanguageToolRuleMatch>, List<AnnotatedTextFragment>> {
    val annotatedTextFragments = ArrayList<AnnotatedTextFragment>()
    val matches = ArrayList<LanguageToolRuleMatch>()
    val stats = CacheRunStats()

    for (codeFragment: CodeFragment in codeFragments) {
      val paragraphs: List<AnnotatedTextFragment> =
        sliceRegionIntoParagraphs(codeFragment, document)
      // Gate only the lookup on paragraphCacheEnabled: when off, every paragraph
      // is treated as a miss (re-checked), but slicing and maxRequestSize batching
      // below still apply. cacheParagraph() likewise skips the store when off.
      val cacheEnabled: Boolean = codeFragment.settings.paragraphCacheEnabled
      // Without a route to the HTTP server, the paragraphs are checked by the
      // bundled LanguageTool, so its earlier results are the ones to reuse.
      val fallsBack: Boolean =
        (this.routeFailure != null) && codeFragment.settings.languageToolHttpServerOfflineFallback
      val lookupBackend: Backend = if (fallsBack) Backend.OfflineFallback else Backend.Configured
      val cached: List<CachedFragment?> =
        paragraphs.map {
          if (cacheEnabled) {
            this.fragmentCache.get(getCacheKey(document.uri, it.codeFragment, lookupBackend))
          } else {
            null
          }
        }

      var i = 0
      while (i < paragraphs.size) {
        val cachedFragment: CachedFragment? = cached[i]
        if (cachedFragment != null) {
          emitCachedParagraph(
            paragraphs[i],
            cachedFragment,
            document,
            annotatedTextFragments,
            matches,
          )
          stats.sliceCount++
          i++
        } else {
          val runEnd: Int =
            extentOfMissRun(paragraphs, cached, i, codeFragment.settings.maxRequestSize)
          checkAndEmitMissRun(
            paragraphs.subList(i, runEnd),
            document,
            annotatedTextFragments,
            matches,
            stats,
          )
          i = runEnd
        }
      }
    }

    logFragmentCacheStats(document.uri, stats)
    return Pair(matches, annotatedTextFragments)
  }

  // Emits an unchanged paragraph from the cache: restores the language it was
  // checked under (matters for "auto"; the cached matches already carry the
  // correct per-match languageShortCode) and reprojects its matches to absolute
  // positions, so a paragraph that merely shifted still lands correctly.
  private fun emitCachedParagraph(
    paragraph: AnnotatedTextFragment,
    cached: CachedFragment,
    document: LtexTextDocumentItem,
    annotatedTextFragments: MutableList<AnnotatedTextFragment>,
    matches: MutableList<LanguageToolRuleMatch>,
  ) {
    val codeFragment: CodeFragment = paragraph.codeFragment
    codeFragment.languageShortCode = cached.detectedLanguageShortCode
    annotatedTextFragments.add(
      AnnotatedTextFragment(
        cached.annotatedText,
        codeFragment,
        document,
        labels = paragraph.labels,
      ),
    )
    matches.addAll(shiftMatchesToAbsolute(cached.relativeMatches, codeFragment, null))

    if (cached.rejectionMessage != null) {
      this.checkErrors += createTooLongError(cached.rejectionMessage, paragraph, null)
    }
  }

  // Exclusive end index of the maximal run of contiguous cache misses starting at
  // `start`, bounded so the run's total request length stays within maxRequestSize. The
  // request length counts the labels that are appended to each paragraph's text
  // (AnnotatedTextFragment.requestLength): counting the plain text alone let a run of
  // paragraphs with formulas exceed the limit, and LanguageTool Premium rejected it with
  // HTTP 413. The first paragraph always joins even if it alone exceeds the
  // cap (a paragraph is never split across requests): it is sent as-is. The local
  // Java backend has no size limit; an HTTP backend may then reject that one
  // oversized request (logged and shown to the user, no diagnostics for that
  // paragraph this check), while every other paragraph still checks normally.
  // This is strictly better than the pre-cache behavior, where one oversized
  // document failed wholesale.
  // A >20k-char paragraph with no blank line is ~6 pages of unbroken prose, i.e.
  // effectively never real text.
  internal fun extentOfMissRun(
    paragraphs: List<AnnotatedTextFragment>,
    cached: List<CachedFragment?>,
    start: Int,
    maxRequestSize: Int,
  ): Int {
    var runLength: Int = paragraphs[start].requestLength
    var end: Int = start + 1
    while ((end < paragraphs.size) && (cached[end] == null)) {
      val nextLength: Int = paragraphs[end].requestLength
      if ((runLength + nextLength) > maxRequestSize) break
      runLength += nextLength
      end++
    }
    return end
  }

  // Checks a run of contiguous cache-miss paragraphs. A one-paragraph run is
  // checked directly; a multi-paragraph run is merged into a single LanguageTool
  // request and the returned matches are split back per paragraph by source
  // offset. Either way each paragraph is cached individually (keeping the cache
  // unit fine-grained) and its matches are emitted at absolute positions.
  private fun checkAndEmitMissRun(
    run: List<AnnotatedTextFragment>,
    document: LtexTextDocumentItem,
    annotatedTextFragments: MutableList<AnnotatedTextFragment>,
    matches: MutableList<LanguageToolRuleMatch>,
    stats: CacheRunStats,
  ) {
    stats.requestCount++
    stats.sliceCount += run.size
    stats.newSliceCount += run.size
    for (paragraph: AnnotatedTextFragment in run) {
      stats.sentChars += paragraph.annotatedText.plainText.length
    }

    if (run.size == 1) {
      val paragraph: AnnotatedTextFragment = run[0]
      val result: FragmentCheck = checkAnnotatedTextFragmentRelative(paragraph, null)
      // A paragraph rejected as too long (413) is cached as one without
      // mistakes: it would be rejected again on every check, and the user would
      // get the message again after every change.
      val tooLongMessage: String? =
        (result as? FragmentCheck.Rejected)
          ?.takeIf {
            it.statusCode == LanguageToolHttpServerRejectedException.STATUS_CODE_TOO_LONG
          }?.message
      if ((result is FragmentCheck.Checked) || (tooLongMessage != null)) {
        cacheParagraph(
          document.uri,
          paragraph,
          result.matches,
          this.lastRequestBackend,
          tooLongMessage,
        )
      }
      annotatedTextFragments.add(paragraph)
      matches.addAll(shiftMatchesToAbsolute(result.matches, paragraph.codeFragment, null))
      return
    }

    val mergedFragment: AnnotatedTextFragment = mergeParagraphRun(run, document)
    val mergedResult: FragmentCheck = checkAnnotatedTextFragmentRelative(mergedFragment, null)
    val backend: Backend = this.lastRequestBackend
    val detectedLanguageShortCode: String = mergedFragment.codeFragment.languageShortCode

    var sourceOffset = 0
    for (paragraph: AnnotatedTextFragment in run) {
      val paragraphSourceLength: Int = sourceLength(paragraph.annotatedText)
      val paragraphSourceEnd: Int = sourceOffset + paragraphSourceLength
      val relativeMatches: List<LanguageToolRuleMatch> =
        mergedResult.matches
          .filter { (it.fromPos >= sourceOffset) && (it.fromPos < paragraphSourceEnd) }
          .map { it.copy(fromPos = it.fromPos - sourceOffset, toPos = it.toPos - sourceOffset) }
      paragraph.codeFragment.languageShortCode = detectedLanguageShortCode
      if (mergedResult is FragmentCheck.Checked) {
        cacheParagraph(document.uri, paragraph, relativeMatches, backend)
      }
      annotatedTextFragments.add(paragraph)
      matches.addAll(shiftMatchesToAbsolute(relativeMatches, paragraph.codeFragment, null))
      sourceOffset += paragraphSourceLength
    }
  }

  // Builds one AnnotatedTextFragment spanning a run of contiguous paragraphs:
  // their AnnotatedTexts are concatenated and their (already adjacent) source
  // substrings joined. fromPos is the first paragraph's, so a merged match's
  // source offset maps back into the run by subtracting each paragraph's
  // cumulative source length.
  private fun mergeParagraphRun(
    run: List<AnnotatedTextFragment>,
    document: LtexTextDocumentItem,
  ): AnnotatedTextFragment {
    val first: CodeFragment = run.first().codeFragment
    val mergedCodeFragment =
      CodeFragment(
        first.codeLanguageId,
        run.joinToString("") { it.codeFragment.code },
        first.fromPos,
        first.settings,
        first.languageShortCode,
      )
    val mergedAnnotatedText: AnnotatedText =
      AnnotatedTextSlicer.mergeAnnotatedTexts(run.map { it.annotatedText })
    return AnnotatedTextFragment(
      mergedAnnotatedText,
      mergedCodeFragment,
      document,
      run.flatMapTo(mutableSetOf()) { it.additionalDictionary },
      mergeLabels(run),
    )
  }

  // The labels of a run of paragraphs, with positions relative to the run.
  private fun mergeLabels(run: List<AnnotatedTextFragment>): List<AnnotatedTextFragment.Label> {
    val labels = ArrayList<AnnotatedTextFragment.Label>()
    var sourceOffset = 0

    for (paragraph: AnnotatedTextFragment in run) {
      paragraph.labels.mapTo(labels) { it.shifted(sourceOffset) }
      sourceOffset += sourceLength(paragraph.annotatedText)
    }

    return labels
  }

  // Caches the matches of a paragraph under the key of the backend that checked
  // it.
  private fun cacheParagraph(
    uri: String,
    paragraph: AnnotatedTextFragment,
    relativeMatches: List<LanguageToolRuleMatch>,
    backend: Backend,
    rejectionMessage: String? = null,
  ) {
    if (!paragraph.codeFragment.settings.paragraphCacheEnabled) return
    this.fragmentCache.put(
      getCacheKey(uri, paragraph.codeFragment, backend),
      CachedFragment(
        paragraph.annotatedText,
        relativeMatches,
        paragraph.codeFragment.languageShortCode,
        rejectionMessage,
      ),
    )
  }

  // FINER-only correctness probe for the incremental cache. After a full check,
  // reports: how many paragraph slices the document produced, how many were
  // misses (re-sent to LanguageTool), the cache occupancy for this document and
  // for the whole process (slice count + checked plain-text characters), the
  // total characters actually sent this check, and how many LanguageTool requests
  // those misses were batched into. A fresh open shows new == slices in 1 request;
  // editing one paragraph shows new == 1 in 1 request. Char counts are
  // String.length (UTF-16 code units), measured on the markup-stripped plain text.
  private fun logFragmentCacheStats(
    uri: String,
    stats: CacheRunStats,
  ) {
    if (!Logging.LOGGER.isLoggable(Level.FINER)) return

    val docStats: CacheStats = this.fragmentCache.stats(uri)
    val totalStats: CacheStats = this.fragmentCache.stats()
    Logging.LOGGER.finer(
      I18n.format(
        "fragmentCacheStats",
        uri,
        stats.sliceCount,
        stats.newSliceCount,
        docStats.entryCount,
        docStats.plainTextChars,
        totalStats.entryCount,
        totalStats.plainTextChars,
        stats.sentChars,
        stats.requestCount,
      ),
    )
  }

  // Per-check accumulator for the FINER cache-stats line.
  private class CacheRunStats {
    var sliceCount = 0
    var newSliceCount = 0
    var requestCount = 0
    var sentChars = 0L
  }

  // Builds a region's AnnotatedText once, then slices it into one
  // AnnotatedTextFragment per prose paragraph (see AnnotatedTextSlicer). Each
  // paragraph gets a synthetic CodeFragment whose code is its source substring
  // and whose fromPos is the region's fromPos plus the paragraph's source offset,
  // so cache keys are position-independent and matches reproject correctly.
  // A skipped region (e.g. after "ltex: enabled=false") is not sliced: its build
  // is empty by design, so it passes through as a single fragment.
  private fun sliceRegionIntoParagraphs(
    region: CodeFragment,
    document: LtexTextDocumentItem,
  ): List<AnnotatedTextFragment> {
    val regionFragment: AnnotatedTextFragment = buildAnnotatedTextFragment(region, document, null)
    if (shouldSkipCheck(region.codeLanguageId, region.settings, null)) {
      return listOf(regionFragment)
    }

    return AnnotatedTextSlicer.slice(regionFragment.annotatedText).map { slice ->
      val paragraphSourceLength: Int = sourceLength(slice.annotatedText)
      val paragraphCodeFragment =
        CodeFragment(
          region.codeLanguageId,
          region.code.substring(slice.sourceFromPos, slice.sourceFromPos + paragraphSourceLength),
          region.fromPos + slice.sourceFromPos,
          region.settings,
          region.languageShortCode,
        )
      val sliceEnd: Int = slice.sourceFromPos + paragraphSourceLength
      AnnotatedTextFragment(
        slice.annotatedText,
        paragraphCodeFragment,
        document,
        regionFragment.additionalDictionary,
        regionFragment.labels
          .filter { (it.fromPos >= slice.sourceFromPos) && (it.fromPos < sliceEnd) }
          .map { it.shifted(-slice.sourceFromPos) },
      )
    }
  }

  // Source length of an AnnotatedText = sum of TEXT and MARKUP part lengths;
  // FAKE_CONTENT exists only in the plain text and contributes zero source
  // characters. Used to recover a paragraph's source substring and to split a
  // merged run's matches back per paragraph.
  private fun sourceLength(annotatedText: AnnotatedText): Int =
    annotatedText.parts.sumOf {
      if (it.type == TextPart.Type.FAKE_CONTENT) 0 else it.part.length
    }

  // The result of one request to LanguageTool. Only a Checked result is cached,
  // and a paragraph rejected as too long: a text that was rejected, not answered
  // or not sent is sent again on the next check.
  private sealed interface FragmentCheck {
    val matches: List<LanguageToolRuleMatch>
      get() = emptyList()

    class Checked(
      override val matches: List<LanguageToolRuleMatch>,
    ) : FragmentCheck

    // The HTTP server rejected the request, see reportRejection.
    class Rejected(
      val statusCode: Int,
      val message: String,
    ) : FragmentCheck

    // The HTTP server gave no answer, see reportMissingAnswer.
    data object Unanswered : FragmentCheck

    // Not sent, as an earlier request of the check was rejected.
    data object Skipped : FragmentCheck
  }

  // The key of a paragraph in the fragment cache. The key holds the settings,
  // and with them the address of the HTTP server and the account, so each backend
  // has its own entries. A paragraph checked by the bundled LanguageTool in place
  // of an unreachable HTTP server gets the key it would have with the bundled
  // LanguageTool as the configured backend, without a server address. Once the
  // server can be reached again, the lookups use the server's key: the paragraphs
  // checked by the bundled LanguageTool are sent to the server, and those that
  // the server checked before are still found.
  private fun getCacheKey(
    uri: String,
    codeFragment: CodeFragment,
    backend: Backend,
  ): FragmentCacheKey =
    FragmentCache.makeKey(
      uri,
      if (backend == Backend.OfflineFallback) {
        codeFragment.copy(settings = codeFragment.settings.copy(_languageToolHttpServerUri = ""))
      } else {
        codeFragment
      },
    )

  private enum class Backend {
    // The backend in the settings.
    Configured,

    // The bundled LanguageTool, in place of an HTTP server that cannot be reached.
    OfflineFallback,
  }

  companion object {
    private const val MAX_LOG_TEXT_LENGTH = 100

    private fun findRouteFailure(
      settingsManager: SettingsManager,
    ): LanguageToolHttpServerUnreachableException? =
      try {
        (settingsManager.languageToolInterface as? LanguageToolHttpInterface)?.checkRouteToServer()
        null
      } catch (e: LanguageToolHttpServerUnreachableException) {
        e
      }

    private fun shouldSkipCheck(
      codeLanguageId: String,
      settings: Settings,
      rangeStartPos: Int?,
    ): Boolean =
      (
        (rangeStartPos == null) &&
          !settings.enabled.contains(codeLanguageId) &&
          (codeLanguageId != "nop") &&
          (codeLanguageId != "plaintext")
      )
  }
}
