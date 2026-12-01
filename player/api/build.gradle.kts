// Foundation Milestone 1: engine-neutral player contract (empty skeleton; PlayerEngine etc. arrive in Milestone 2).
// Kotlin Multiplatform module. Targets: Android (phone + TV, minSdk 24) and JVM (desktop, Windows first).
// No iOS target for now (owner decision 2026-12-01). commonMain must stay free of Android and JVM-only APIs.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
  android {
    namespace = "dev.asfakul.yumeiro.player.api"
    compileSdk = 37
    minSdk = 24 // TV flavour minimum; the phone app (minSdk 28) consumes the same artefact
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
  }
  jvm {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
  }

  sourceSets {
    jvmTest.dependencies { implementation(libs.junit) }
  }
}
