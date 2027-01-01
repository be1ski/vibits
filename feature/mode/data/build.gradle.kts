plugins {
  id("vibits.kmp.library")
  id("vibits.kmp.metro")
}

kotlin {
  sourceSets {
    commonMain {
      dependencies {
        implementation(projects.core.platform)
        implementation(projects.feature.mode.domain)
      }
    }
    getByName("desktopTest") {
      dependencies {
        implementation(projects.core.platform.testing)
      }
    }
    androidMain {
      dependencies {
        implementation(libs.androidx.core.ktx)
      }
    }
    wasmJsMain {
      dependencies {
        implementation(libs.kotlinx.browser)
      }
    }
  }
}
