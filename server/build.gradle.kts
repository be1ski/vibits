import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi

plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.kotlin.serialization)
  id("org.jetbrains.kotlinx.kover")
}

kotlin {
  jvm("desktop") {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    binaries {
      executable {
        mainClass.set("space.be1ski.vibits.server.MainKt")
        applicationName = "vibits-server"
      }
    }
  }

  compilerOptions {
    allWarningsAsErrors.set(true)
  }

  sourceSets {
    getByName("desktopMain") {
      dependencies {
        implementation(project(":contract"))
        implementation(libs.ktor.client.cio)
        implementation(libs.ktor.server.cio)
        implementation(libs.ktor.server.core)
        implementation(libs.ktor.server.cors)
        implementation(libs.ktor.server.status.pages)
        // Ktor logs exceptions with their messages, and a message can quote what a person wrote.
        runtimeOnly(libs.slf4j.nop)
      }
    }
    getByName("desktopTest") {
      dependencies {
        implementation(kotlin("test"))
        implementation(libs.kotlinx.coroutines.test)
        implementation(libs.ktor.client.mock)
        implementation(libs.ktor.server.test.host)
      }
    }
  }
}

tasks.named<Test>("desktopTest") {
  // The tests read these files, so a change of one has to run them again.
  inputs.dir("records")
  inputs.dir(rootProject.file("contract/examples"))
  // A zone nobody uses, so that code which reads the zone of the process is noticed.
  systemProperty("user.timezone", "Pacific/Chatham")
}

dependencies {
  // One report for both modules, for a change that touches nothing else.
  kover(project(":contract"))
}
