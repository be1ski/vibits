plugins {
  id("vibits.kmp.library")
  id("vibits.kmp.metro")
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        implementation(projects.core.platform)
        implementation(projects.core.utils)
        implementation(projects.feature.journal.domain)
        implementation(projects.feature.onboarding.domain)
        implementation(libs.kotlinx.datetime)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.feature.journal.domain.testing)
        implementation(projects.feature.onboarding.domain.testing)
      }
    }
  }
}
