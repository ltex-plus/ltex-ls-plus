/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package org.bsplines.ltexls.settings

import org.bsplines.ltexls.languagetool.LanguageToolHttpInterface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class SettingsManagerTest {
  @Test
  fun testBackendReuseAndSettingsUpdates() {
    val settings = Settings(_languageToolHttpServerUri = "http://localhost:8081")
    val manager = SettingsManager(settings)
    val backend = assertIs<LanguageToolHttpInterface>(manager.languageToolInterface)
    val dictionaries = mapOf("en-US" to setOf("LTeX"))

    manager.settings =
      settings.copy(_allDictionaries = dictionaries, _languageToolOrgUsername = "new-user")
    assertSame(backend, manager.languageToolInterface)
    assertEquals(dictionaries, backend.allDictionaries)
    assertEquals("new-user", backend.languageToolOrgUsername)

    manager.settings = settings.copy(_languageToolHttpServerUri = "http://localhost:8082")
    val replacement = assertIs<LanguageToolHttpInterface>(manager.languageToolInterface)
    assertNotSame(backend, replacement)
    assertEquals("http://localhost:8082/v2/check", replacement.getURIString())
  }
}
