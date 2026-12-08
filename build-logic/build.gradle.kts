plugins { `kotlin-dsl` }

dependencies {
  // Item 59: build-time bytecode fix for jsoup's W3C DOM bridge (see JsoupW3cDoctypeFix.kt). compileOnly: the app's
  // own AGP (same plugins block) provides these classes at runtime, so the versions can never drift.
  compileOnly("com.android.tools.build:gradle-api:${libs.versions.agp.get()}")
  compileOnly("org.ow2.asm:asm:9.8")
}

gradlePlugin {
  plugins {
    create("jsoupDoctypeFix") {
      id = "yumeiro.jsoup-doctype-fix"
      implementationClass = "dev.asfakul.gradlefix.JsoupDoctypeFixPlugin"
    }
  }
}
