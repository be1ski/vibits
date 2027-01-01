plugins {
  id("vibits.kmp.library")
  id("vibits.kmp.metro")
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        implementation(projects.core.platform)
        implementation(projects.core.ui)
        implementation(projects.core.utils)
        implementation(projects.feature.auth.domain)
        implementation(projects.feature.journal.domain)
        implementation(projects.feature.memos.domain)
        implementation(projects.feature.onboarding.domain)
        implementation(projects.feature.settings.domain)
        implementation(projects.feature.sync.domain)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.feature.auth.domain.testing)
        implementation(projects.feature.journal.domain.testing)
        implementation(projects.feature.memos.domain.testing)
        implementation(projects.feature.mode.domain.testing)
        implementation(projects.feature.onboarding.domain.testing)
        implementation(projects.feature.settings.domain.testing)
        implementation(projects.feature.sync.domain.testing)
      }
    }
  }
}
