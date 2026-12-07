plugins { `kotlin-dsl` }

dependencies {
  // Item 59: build-time bytecode fix for jsoup's W3C DOM bridge (see JsoupW3cDoctypeFix.kt).
  compileOnly("com.android.tools.build:gradle-api:9.5.1")
  compileOnly("org.ow2.asm:asm:9.8")
}
