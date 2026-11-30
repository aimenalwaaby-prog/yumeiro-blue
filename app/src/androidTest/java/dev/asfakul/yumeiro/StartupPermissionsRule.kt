package dev.asfakul.yumeiro

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Grants the permissions the app asks for at start (media, notifications) BEFORE the activity opens, so Android's
 * permission dialog never covers the app during a test. Put it at a lower `order` than the compose rule.
 * (r30: on TV api34 the dialog sat on top and the compose rule found no hierarchy.)
 */
class StartupPermissionsRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val inst = InstrumentationRegistry.getInstrumentation()
            val pkg = inst.targetContext.packageName
            listOf(
                "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_AUDIO",
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.POST_NOTIFICATIONS",
            ).forEach { runCatching { inst.uiAutomation.grantRuntimePermission(pkg, it) } }
            base.evaluate()
        }
    }
}
