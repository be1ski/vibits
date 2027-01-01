plugins {
  id("vibits.kmp.library")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        implementation(projects.core.platform)
        implementation(projects.core.utils)
        implementation(projects.feature.auth.domain)
        implementation(projects.feature.journal.domain)
        implementation(libs.ktor.client.core)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.core.platform.testing)
        implementation(projects.feature.journal.domain.testing)
        implementation(libs.ktor.client.mock)
      }
    }
    desktopTest {
      dependencies {
        implementation(libs.ktor.client.okhttp)
      }
    }
    wasmJsMain {
      dependencies {
        implementation(libs.kotlinx.browser)
      }
    }
  }
}

tasks.named<Test>("desktopTest") {
  // The tests read these files, so a change of one has to run them again.
  inputs.dir(rootProject.file("contract/examples"))
}
