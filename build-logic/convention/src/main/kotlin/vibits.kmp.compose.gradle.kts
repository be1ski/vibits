plugins {
  id("vibits.kmp.library")
  id("org.jetbrains.compose")
  id("org.jetbrains.kotlin.plugin.compose")
}

val libs = the<org.gradle.accessors.dm.LibrariesForLibs>()

kotlin {
  sourceSets {
    getByName("desktopTest") {
      dependencies {
        implementation(libs.compose.ui.test)
      }
    }
  }
}
