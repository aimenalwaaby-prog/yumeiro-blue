pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    // CloudStream extension API (and its NiceHttp / NewPipeExtractor deps) is published on JitPack.
    maven("https://jitpack.io") {
      content {
        includeGroup("com.github.recloudstream.cloudstream")
        includeGroup("com.github.Blatzar")
        includeGroup("com.github.mihonapp") // injekt (Aniyomi / Mihon extensions)
        includeGroup("com.github.teamnewpipe")
        includeGroupByRegex("com\\.github\\.TeamNewPipe.*")
      }
    }
  }
}

rootProject.name = "Yumeiro"

include(":app")
// G12 X2: cold-start Macrobenchmark + baseline profile generator for the R8 preview build.
include(":benchmark")

// Foundation Milestone 1: shared modules (Kotlin Multiplatform, Android + JVM desktop targets, no iOS target).
// Android stays the primary app (:app, phone + TV flavours). See yumeiro-docs foundation/architecture/TARGET_STRUCTURE.md.
include(":core:model")
include(":core:common")
include(":player:api")
include(":player:controller")
