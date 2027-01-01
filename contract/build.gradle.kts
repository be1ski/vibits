plugins {
  id("vibits.kmp.library")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        api(libs.kotlinx.datetime)
        api(libs.kotlinx.serialization.json)
      }
    }
  }
}

tasks.named<Test>("desktopTest") {
  // The test reads these files, so a change of one has to run it again.
  inputs.dir("examples")
  // A zone nobody uses, so that code which reads the zone of the process is noticed.
  systemProperty("user.timezone", "Pacific/Chatham")
}
