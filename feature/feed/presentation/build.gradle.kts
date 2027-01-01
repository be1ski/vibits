plugins {
  id("vibits.kmp.feature.presentation")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        implementation(projects.contract)
        implementation(projects.feature.habits.domain)
        implementation(projects.feature.journal.domain)
        implementation(libs.compose.material)
        implementation(libs.kotlinx.datetime)
        implementation(libs.kotlinx.serialization.json)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.feature.journal.domain.testing)
      }
    }
  }
}
