plugins {
  id("vibits.kmp.library")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        api(projects.contract)
        api(projects.core.platform)
        api(libs.kotlinx.coroutines.core)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.feature.journal.domain.testing)
      }
    }
  }
}

tasks.named<Test>("desktopTest") {
  // UnsentTest reads these files, so a change of one has to run it again.
  inputs.dir(rootProject.file("contract/examples"))
}
