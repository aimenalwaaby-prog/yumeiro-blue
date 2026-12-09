package dev.asfakul.gradlefix

import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationScope
import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

/** Item 59: registers [JsoupW3cDoctypeFix] on every variant of the module it is applied to (after AGP). */
class JsoupDoctypeFixPlugin : Plugin<Project> {
  override fun apply(project: Project) {
    project.plugins.withId("com.android.application") {
      val components = project.extensions.getByType(AndroidComponentsExtension::class.java)
      components.onVariants(components.selector().all()) { variant ->
        variant.instrumentation.transformClassesWith(JsoupW3cDoctypeFix::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COPY_FRAMES)
      }
    }
  }
}
