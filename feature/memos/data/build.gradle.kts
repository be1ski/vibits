plugins {
  id("vibits.kmp.library")
  id("vibits.kmp.metro")
  id("vibits.kmp.room")
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  sourceSets {
    val nonWasmMain =
      create("nonWasmMain") {
        dependsOn(commonMain.get())
        dependencies {
          implementation(libs.androidx.room.runtime)
        }
      }

    commonMain {
      dependencies {
        implementation(projects.core.platform)
        implementation(projects.core.utils)
        implementation(projects.feature.auth.domain)
        implementation(projects.feature.habits.domain)
        implementation(projects.feature.memos.domain)
        implementation(projects.feature.mode.domain)
        implementation(projects.feature.sync.domain)
        implementation(libs.kotlinx.datetime)
        implementation(libs.ktor.client.content.negotiation)
        implementation(libs.ktor.client.core)
        implementation(libs.ktor.serialization.kotlinx.json)
      }
    }

    commonTest {
      dependencies {
        implementation(projects.feature.auth.domain.testing)
        implementation(projects.feature.memos.domain.testing)
        implementation(projects.feature.sync.data)
        implementation(projects.feature.sync.domain.testing)
        implementation(libs.ktor.client.mock)
      }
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
        implementation(libs.kotlinx.browser)
      }
    }
  }
}
