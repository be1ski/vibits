plugins {
  id("vibits.kmp.library")
  id("vibits.kmp.metro")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  sourceSets {
    val nonWasmMain =
      create("nonWasmMain") {
        dependsOn(commonMain.get())
        dependencies {
          implementation(libs.androidx.room.runtime)
          implementation(projects.feature.memos.data)
        }
      }

    commonMain {
      dependencies {
        implementation(projects.core.platform)
        implementation(projects.core.utils)
        implementation(projects.feature.auth.domain)
        implementation(projects.feature.habits.domain)
        implementation(projects.feature.memos.domain)
        implementation(projects.feature.sync.domain)
        implementation(libs.kotlinx.coroutines.core)
        implementation(libs.kotlinx.datetime)
        implementation(libs.kotlinx.serialization.json)
      }
    }

    commonTest {
      dependencies {
        implementation(projects.feature.auth.domain.testing)
        implementation(projects.feature.journal.domain.testing)
        implementation(projects.feature.memos.data)
        implementation(projects.feature.memos.domain.testing)
        implementation(projects.feature.mode.domain.testing)
        implementation(projects.feature.onboarding.domain.testing)
        implementation(projects.feature.settings.domain.testing)
        implementation(projects.feature.sync.domain.testing)
      }
    }

    desktopTest {
      // The migration tests build a file of an old version from its exported schema.
      resources.srcDir(rootProject.file("feature/memos/data/schemas"))
    }

    androidMain {
      dependsOn(nonWasmMain)
    }

    desktopMain {
      dependsOn(nonWasmMain)
      dependencies {
        implementation(libs.androidx.sqlite.bundled)
      }
    }

    iosMain {
      dependsOn(nonWasmMain)
      dependencies {
        implementation(libs.androidx.sqlite.bundled)
      }
    }

    wasmJsMain {
      dependencies {
        implementation(projects.feature.memos.data)
        implementation(libs.kotlinx.browser)
      }
    }
  }
}
