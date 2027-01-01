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

// Makes the Java process return memory that it no longer uses to the operating
// system. After a check, most of the heap is free, and by default an idle
// process keeps it: it collects garbage only when the heap fills up, and keeps
// up to 70% of the heap free afterwards.
object UnusedHeap {
  private const val MIN_HEAP_FREE_RATIO = "MinHeapFreeRatio"
  private const val MAX_HEAP_FREE_RATIO = "MaxHeapFreeRatio"
  private const val PERIODIC_GC_INTERVAL = "G1PeriodicGCInterval"

  // Read and set options of the running JVM.
  internal interface JvmOptions {
    // Whether the option exists and has its default value, which means that
    // the user did not set it when starting the process.
    fun isDefault(name: String): Boolean

    fun set(
      name: String,
      value: String,
    )
  }

  private class HotSpotJvmOptions : JvmOptions {
    private val bean: HotSpotDiagnosticMXBean =
      ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean::class.java)

    override fun isDefault(name: String): Boolean =
      try {
        this.bean.getVMOption(name).origin == VMOption.Origin.DEFAULT
      } catch (e: IllegalArgumentException) {
        Logging.LOGGER.finer("The JVM has no option '$name': $e")
        false
      }

    override fun set(
      name: String,
      value: String,
    ) {
      this.bean.setVMOption(name, value)
    }
  }

  // Sets the options below in the running JVM, which a HotSpot JVM allows for
  // them. An option that the user set when starting the process keeps its value.
  // On a JVM that does not allow it, a message is logged and nothing changes.
  //
  // - MinHeapFreeRatio and MaxHeapFreeRatio: after a garbage collection, keep
  //   between 10% and 20% of the heap free, and return the rest.
  // - G1PeriodicGCInterval: collect garbage when none was collected for 60 s,
  //   so that an idle process returns memory too. Only the default garbage
  //   collector, G1, has this option.
  fun returnToOperatingSystem() {
    returnToOperatingSystem { HotSpotJvmOptions() }
  }

  @Suppress("TooGenericExceptionCaught")
  internal fun returnToOperatingSystem(getJvmOptions: () -> JvmOptions) {
    try {
      val optionsSet: List<String> = setOptions(getJvmOptions())
      if (optionsSet.isNotEmpty()) {
        Logging.LOGGER.fine(
          I18n.format("setJvmOptionsToReturnUnusedHeap", optionsSet.joinToString()),
        )
      }
    } catch (e: RuntimeException) {
      Logging.LOGGER.fine(I18n.format("couldNotSetJvmOptionsToReturnUnusedHeap", e.toString()))
    } catch (e: LinkageError) {
      Logging.LOGGER.fine(I18n.format("couldNotSetJvmOptionsToReturnUnusedHeap", e.toString()))
    }
  }

  // Returns the options that were set, as "name=value". The two ratios are set
  // together or not at all, as the JVM rejects a minimum above the maximum.
  private fun setOptions(jvmOptions: JvmOptions): List<String> {
    val options = ArrayList<Pair<String, String>>()

    if (jvmOptions.isDefault(MIN_HEAP_FREE_RATIO) && jvmOptions.isDefault(MAX_HEAP_FREE_RATIO)) {
      options.add(Pair(MIN_HEAP_FREE_RATIO, HEAP_FREE_RATIO_MIN_PERCENT))
      options.add(Pair(MAX_HEAP_FREE_RATIO, HEAP_FREE_RATIO_MAX_PERCENT))
    }

    if (jvmOptions.isDefault(PERIODIC_GC_INTERVAL)) {
      options.add(Pair(PERIODIC_GC_INTERVAL, PERIODIC_GC_INTERVAL_MILLISECONDS))
    }

    for ((name: String, value: String) in options) jvmOptions.set(name, value)
    return options.map { (name: String, value: String) -> "$name=$value" }
  }

  private const val HEAP_FREE_RATIO_MIN_PERCENT = "10"
  private const val HEAP_FREE_RATIO_MAX_PERCENT = "20"
  private const val PERIODIC_GC_INTERVAL_MILLISECONDS = "60000"
}
