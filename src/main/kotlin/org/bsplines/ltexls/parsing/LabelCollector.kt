/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.parsing

import org.bsplines.ltexls.parsing.latex.LatexAnnotatedTextBuilder
import org.bsplines.ltexls.settings.Settings
import org.languagetool.markup.AnnotatedText
import org.languagetool.markup.AnnotatedTextBuilder

// Collects the labels of a CodeAnnotatedTextBuilder: text inside formulas, such
// as `max` in `$v_\text{max}$`, and the text of inline footnotes in Org. Between
// start and end, the builder adds its text and markup to `builder`.
class LabelCollector {
  private val labelList = mutableListOf<AnnotatedTextFragment.Label>()
  private var fromPos = 0
  private var isProse = false

  var builder: AnnotatedTextBuilder? = null
    private set

  val labels: List<AnnotatedTextFragment.Label>
    get() = this.labelList

  val isOpen: Boolean
    get() = (this.builder != null)

  // Opens a label whose first character is at sourcePos. A label with isProse,
  // such as the text of a footnote, is checked with all rules.
  fun start(
    sourcePos: Int,
    isProse: Boolean = false,
  ) {
    this.builder = TextJoiningBuilder()
    this.fromPos = sourcePos
    this.isProse = isProse
  }

  // Collects the labels of LaTeX math that a builder replaces as a whole, such
  // as `$v_\text{max}$` in Markdown or Org, whose source starts at sourcePos. A
  // LaTeX builder converts the math, numbering its placeholders from
  // dummyCounter on. Returns the counter to continue with: after the highest
  // number in a label, such as that of `\(x\)` in `\text{for all \(x\)}`, so
  // that no other placeholder gets it. The number the LaTeX builder gave the
  // formula itself is not kept: the calling builder replaces the formula with
  // its own placeholder.
  fun addLatexMath(
    mathCode: String,
    sourcePos: Int,
    settings: Settings,
    dummyCounter: Int,
  ): Int {
    val latexBuilder = LatexAnnotatedTextBuilder("latex")
    latexBuilder.setSettings(settings)
    latexBuilder.dummyCounter = dummyCounter
    latexBuilder.addCode(mathCode).build()
    var nextCounter: Int = dummyCounter

    for (label: AnnotatedTextFragment.Label in latexBuilder.labels) {
      this.labelList.add(label.shifted(sourcePos))

      for (word: String in label.placeholders.flatMap { it.words }) {
        for (number: MatchResult in NUMBER_REGEX.findAll(word)) {
          nextCounter = maxOf(nextCounter, number.value.toInt() + 1)
        }
      }
    }

    return nextCounter
  }

  // Adds a label of plain text whose source starts at sourcePos, such as `high`
  // in the Org superscript `x^{high}`. Text with no letter adds none, as there is
  // nothing in it to check.
  fun addPlainText(
    text: String,
    sourcePos: Int,
  ) {
    if (text.none { it.isLetter() }) return
    this.labelList.add(
      AnnotatedTextFragment.Label(sourcePos, AnnotatedTextBuilder().addText(text).build()),
    )
  }

  // Closes the label. A label with no plain text other than whitespace is dropped.
  // The labels of formulas inside it were added while it was open; it goes
  // before them, so that the labels stay in document order.
  fun end() {
    val labelText: AnnotatedText = this.builder?.build() ?: return
    this.builder = null
    if (labelText.plainText.isNotBlank()) {
      val index: Int = this.labelList.indexOfFirst { it.fromPos >= this.fromPos }
      this.labelList.add(
        if (index < 0) this.labelList.size else index,
        AnnotatedTextFragment.Label(this.fromPos, labelText, this.isProse),
      )
    }
  }

  // LanguageTool's AnnotatedTextBuilder makes one TEXT part of each addText
  // call, and the LaTeX builder adds text one character at a time. This builder
  // joins consecutive text into one TEXT part, as CodeAnnotatedTextBuilder does
  // for the prose. LanguageToolRuleMatch cuts Premium matches at the end of the
  // TEXT part where they start, so a label of one-character parts would cut a
  // misspelled word after its first letter.
  private class TextJoiningBuilder : AnnotatedTextBuilder() {
    private val pendingText = StringBuilder()

    override fun addText(text: String?): AnnotatedTextBuilder {
      this.pendingText.append(text ?: "")
      return this
    }

    override fun addMarkup(markup: String?): AnnotatedTextBuilder {
      addPendingText()
      return super.addMarkup(markup)
    }

    override fun addMarkup(
      markup: String?,
      interpretAs: String?,
    ): AnnotatedTextBuilder {
      addPendingText()
      return super.addMarkup(markup, interpretAs)
    }

    override fun build(): AnnotatedText {
      addPendingText()
      return super.build()
    }

    private fun addPendingText() {
      if (this.pendingText.isNotEmpty()) {
        super.addText(this.pendingText.toString())
        this.pendingText.setLength(0)
      }
    }
  }

  companion object {
    // A placeholder has one number, a citation one or two: `[3]`, `[3, 4]`.
    private val NUMBER_REGEX = Regex("[0-9]+")
  }
}
