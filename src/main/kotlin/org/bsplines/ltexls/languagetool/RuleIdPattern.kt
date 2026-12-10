/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.languagetool

import java.util.concurrent.ConcurrentHashMap

// Matches rule IDs against entries of ltex.disabledRules and
// ltex.labels.disabledRules. An entry is a rule ID, in which `*` stands for any
// run of characters: `QB_NEW_*` matches every rule whose ID starts with
// `QB_NEW_`, and `QB_NEW_*_PUNCTUATION_*` every one with `_PUNCTUATION_` after
// that. Rule IDs consist of letters, digits and `_`, so `*` is never part of one.
object RuleIdPattern {
  private val regexes = ConcurrentHashMap<String, Regex>()

  fun matchesAny(
    entries: Set<String>,
    ruleId: String?,
  ): Boolean {
    if (ruleId == null) return false
    if (entries.contains(ruleId)) return true
    return entries.any { it.contains('*') && getRegex(it).matches(ruleId) }
  }

  // The entries that are rule IDs, without the ones that contain `*`. Only these
  // are disabled in LanguageTool itself before the check, as LanguageTool takes
  // rule IDs only; an entry with `*` is applied after the check, by matchesAny.
  fun selectRuleIds(entries: Set<String>): Set<String> =
    entries.filterNotTo(LinkedHashSet()) { it.contains('*') }

  private fun getRegex(entry: String): Regex =
    this.regexes.getOrPut(entry) {
      Regex(entry.split('*').joinToString(".*") { Regex.escape(it) })
    }
}
