plugins {
  id("vibits.kmp.feature.presentation")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        implementation(projects.feature.auth.domain)
        implementation(projects.feature.habits.domain)
        implementation(projects.feature.journal.domain)
        implementation(projects.feature.memos.domain)
        implementation(projects.feature.settings.domain)
        implementation(projects.feature.sync.domain)
        implementation(libs.compose.material)
        implementation(libs.kotlinx.datetime)
        implementation(libs.kotlinx.serialization.json)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.core.platform.testing)
        implementation(projects.feature.auth.domain.testing)
        implementation(projects.feature.memos.domain.testing)
        implementation(projects.feature.settings.domain.testing)
        implementation(projects.feature.sync.domain.testing)
      }
    }
  }
}
