subprojects {
  tasks.withType<Test>().configureEach {
    // Without it macOS takes a test JVM that touches AWT for a foreground app and switches the Space to it.
    systemProperty("apple.awt.UIElement", "true")
    // Each leads the data folder of the app out of the home that a test gives it, and to the real one. Blank is unset.
    // Set while Gradle is configured, they would put the whole environment of that run into the configuration cache.
    doFirst { listOf("APPDATA", "XDG_DATA_HOME").forEach { (this as Test).environment(it, "") } }
  }
}

tasks.register("checkJvm") {
  group = "verification"
  description = "Runs JVM checks: ktlint, detekt, compile, and tests (Linux-safe)"
  dependsOn("checkConventions")
  subprojects {
    plugins.withId("org.jetbrains.kotlin.multiplatform") {
      tasks.findByName("ktlintCheck")?.let { dependsOn(it) }
      tasks.findByName("detekt")?.let { dependsOn(it) }
      tasks.findByName("desktopTest")?.let { dependsOn(it) }
    }
  }
  dependsOn(":app:android:ktlintCheck", ":app:android:detekt", ":app:android:compileDebugKotlin")
  dependsOn(":app:desktop:detekt", ":app:desktop:compileKotlinDesktop")
  dependsOn(":app:web:detekt", ":app:web:compileKotlinWasmJs")
}

tasks.register("checkIos") {
  group = "verification"
  description = "Runs iOS checks: compile, tests included"
  subprojects {
    plugins.withId("org.jetbrains.kotlin.multiplatform") {
      tasks.findByName("compileKotlinIosArm64")?.let { dependsOn(it) }
      tasks.findByName("compileTestKotlinIosArm64")?.let { dependsOn(it) }
    }
  }
}

tasks.register("checkAll") {
  group = "verification"
  description = "Runs all checks including iOS"
  dependsOn("checkJvm", "checkIos")
}
