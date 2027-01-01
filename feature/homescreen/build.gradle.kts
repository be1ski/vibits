plugins {
  id("vibits.kmp.compose")
  id("vibits.kmp.metro")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  android {
    androidResources {
      enable = true
    }
  }

  sourceSets {
    commonMain {
      dependencies {
        api(projects.core.elm)
        api(projects.core.env)
        api(projects.core.platform)
        api(projects.core.strings)
        api(projects.core.ui)
        api(projects.core.utils)
        api(projects.feature.auth.data)
        api(projects.feature.auth.domain)
        api(projects.feature.changelog.data)
        api(projects.feature.changelog.domain)
        api(projects.feature.habits.domain)
        api(projects.feature.habits.presentation)
        api(projects.feature.journal.domain)
        api(projects.feature.memos.data)
        api(projects.feature.memos.domain)
        api(projects.feature.memos.presentation)
        api(projects.feature.mode.data)
        api(projects.feature.mode.domain)
        api(projects.feature.mode.presentation)
        api(projects.feature.onboarding.data)
        api(projects.feature.onboarding.domain)
        api(projects.feature.onboarding.presentation)
        api(projects.feature.settings.data)
        api(projects.feature.settings.domain)
        api(projects.feature.settings.presentation)
        api(projects.feature.sync.data)
        api(projects.feature.sync.domain)
        implementation(libs.compose.foundation)
        implementation(libs.compose.material3)
        implementation(libs.compose.resources)
        implementation(libs.compose.runtime)
        implementation(libs.compose.ui)
        implementation(libs.kotlinx.coroutines.core)
        implementation(libs.kotlinx.datetime)
        implementation(libs.kotlinx.serialization.json)
        implementation(libs.ktor.client.content.negotiation)
        implementation(libs.ktor.client.core)
        implementation(libs.ktor.serialization.kotlinx.json)
      }
    }
    commonTest {
      dependencies {
        implementation(projects.core.elm.test)
        implementation(projects.feature.changelog.domain.testing)
        implementation(projects.feature.journal.domain.testing)
        implementation(projects.feature.settings.domain.testing)
        implementation(libs.ktor.client.mock)
      }
    }
    desktopTest {
      dependencies {
        implementation(projects.core.platform.testing)
        implementation(projects.core.ui.testing)
        implementation(projects.feature.auth.domain.testing)
        implementation(projects.feature.feed.presentation)
        implementation(projects.feature.memos.domain.testing)
        implementation(projects.feature.mode.domain.testing)
        implementation(projects.feature.onboarding.domain.testing)
        implementation(projects.feature.sync.domain.testing)
      }
    }
    androidMain {
      dependencies {
        implementation(libs.androidx.core.ktx)
        implementation(libs.ktor.client.okhttp)
      }
    }
    desktopMain {
      dependencies {
        implementation(libs.kotlinx.coroutines.swing)
        implementation(libs.ktor.client.okhttp)
        implementation(libs.slf4j.simple)
      }
    }
    iosMain {
      dependencies {
        implementation(libs.ktor.client.darwin)
      }
    }
    wasmJsMain {
      dependencies {
        implementation(libs.ktor.client.js)
      }
    }
  }
}

tasks.register<Test>("heroDesktopTest") {
  group = "hero"
  description = "Generate hero image via Compose test"
  val dt = tasks.named<Test>("desktopTest")
  dependsOn(dt)
  testClassesDirs = files(dt.map { it.testClassesDirs.files })
  classpath = files(dt.map { it.classpath.files })
  filter.includeTestsMatching("*.HeroImageTest")
  systemProperty(
    "hero.buildDir",
    rootProject.layout.buildDirectory
      .get()
      .asFile
      .absolutePath,
  )
  outputs.upToDateWhen { false }
  mustRunAfter(rootProject.tasks.named("screenshotTests"))
}
