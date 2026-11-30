/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * The CI emulators run with animations off (device-check.yml: disable-animations), which the app reads as the
 * person's "Remove animations" and answers with reduced motion. A test that measures a motion turns the three
 * system scales on *before* the activity starts (use it as the outer rule, order 0) and puts them back afterwards.
 */
class AnimationsOnRule : TestRule {
    private val scales = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val saved = scales.associateWith { FirstRun.shell("settings get global $it").trim() }
            scales.forEach { FirstRun.shell("settings put global $it 1") }
            try { base.evaluate() } finally {
                saved.forEach { (k, v) -> FirstRun.shell("settings put global $k ${if (v == "null" || v.isBlank()) "0" else v}") }
            }
        }
    }
}
