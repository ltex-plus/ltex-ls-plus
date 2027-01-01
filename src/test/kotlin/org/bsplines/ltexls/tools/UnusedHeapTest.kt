/* Copyright (C) 2019-2025
 * Julian Valentin, Daniel Spitzer, LTeX+ Development Community
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.bsplines.ltexls.tools

import com.sun.management.HotSpotDiagnosticMXBean
import com.sun.management.VMOption
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class UnusedHeapTest {
  private class FakeJvmOptions(
    private val setByUser: Set<String> = emptySet(),
    private val failure: Throwable? = null,
  ) : UnusedHeap.JvmOptions {
    val optionsSet: MutableList<String> = ArrayList()

    override fun isDefault(name: String): Boolean = !this.setByUser.contains(name)

    override fun set(
      name: String,
      value: String,
    ) {
      if (this.failure != null) throw this.failure
      this.optionsSet.add("$name=$value")
    }
  }

  @Test
  fun testSetsOptionsThatTheUserDidNotSet() {
    val allDefault = FakeJvmOptions()
    UnusedHeap.returnToOperatingSystem { allDefault }
    assertEquals(
      listOf("MinHeapFreeRatio=10", "MaxHeapFreeRatio=20", "G1PeriodicGCInterval=60000"),
      allDefault.optionsSet,
    )

    // One ratio set by the user: both ratios are left as they are.
    val maximumSet = FakeJvmOptions(setOf("MaxHeapFreeRatio"))
    UnusedHeap.returnToOperatingSystem { maximumSet }
    assertEquals(listOf("G1PeriodicGCInterval=60000"), maximumSet.optionsSet)

    val minimumSet = FakeJvmOptions(setOf("MinHeapFreeRatio"))
    UnusedHeap.returnToOperatingSystem { minimumSet }
    assertEquals(listOf("G1PeriodicGCInterval=60000"), minimumSet.optionsSet)

    val intervalSet = FakeJvmOptions(setOf("G1PeriodicGCInterval"))
    UnusedHeap.returnToOperatingSystem { intervalSet }
    assertEquals(listOf("MinHeapFreeRatio=10", "MaxHeapFreeRatio=20"), intervalSet.optionsSet)

    val allSet =
      FakeJvmOptions(setOf("MinHeapFreeRatio", "MaxHeapFreeRatio", "G1PeriodicGCInterval"))
    UnusedHeap.returnToOperatingSystem { allSet }
    assertEquals(emptyList(), allSet.optionsSet)
  }

  // A JVM that does not allow setting the options: nothing is thrown.
  @Test
  fun testFailureIsLogged() {
    UnusedHeap.returnToOperatingSystem { FakeJvmOptions(failure = IllegalArgumentException()) }
    UnusedHeap.returnToOperatingSystem { FakeJvmOptions(failure = NoClassDefFoundError()) }
    UnusedHeap.returnToOperatingSystem { throw UnsupportedOperationException() }
  }

  // In the JVM of the tests, which is a HotSpot JVM: afterwards none of the
  // options has its default origin, whether this call or the command line set it.
  @Test
  fun testSetsOptionsOfRunningJvm() {
    UnusedHeap.returnToOperatingSystem()
    val bean: HotSpotDiagnosticMXBean =
      ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean::class.java)

    for (name: String in listOf("MinHeapFreeRatio", "MaxHeapFreeRatio", "G1PeriodicGCInterval")) {
      assertNotEquals(VMOption.Origin.DEFAULT, bean.getVMOption(name).origin, name)
    }

    UnusedHeap.returnToOperatingSystem()
  }
}
