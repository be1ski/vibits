plugins {
  id("vibits.kmp.library")
  id("vibits.kmp.metro")
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        api(projects.core.platform)
        implementation(projects.core.utils)
        implementation(projects.feature.journal.domain)
        implementation(libs.kotlinx.coroutines.core)
        implementation(libs.kotlinx.serialization.json)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.core.platform.testing)
        implementation(projects.feature.journal.domain.testing)
        implementation(projects.feature.settings.domain.testing)
      }
    }
  }
}
