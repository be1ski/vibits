import org.jetbrains.compose.desktop.application.tasks.AbstractRunDistributableTask

val appVersion: String = providers.gradleProperty("appVersion").getOrElse("1.0.0")

plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.compose.multiplatform)
  alias(libs.plugins.kotlin.compose)
}

kotlin {
  jvm("desktop")

  sourceSets {
    getByName("desktopMain") {
      dependencies {
        implementation(libs.compose.resources)
        implementation(libs.compose.ui)
        implementation(libs.kotlinx.coroutines.swing)
        implementation(project(":core:platform"))
        implementation(project(":core:strings"))
        implementation(project(":feature:homescreen"))
      }
    }
    getByName("desktopTest") {
      dependencies {
        implementation(kotlin("test"))
        implementation(project(":core:platform:testing"))
      }
    }
  }
}

compose.desktop {
  application {
    mainClass = "space.be1ski.vibits.desktop.DesktopMainKt"
    nativeDistributions {
      targetFormats(
        org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg,
        org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
      )
      packageName = "Vibits"
      packageVersion = appVersion
      jvmArgs += "-Dvibits.version=$appVersion"

      macOS {
        iconFile.set(project.file("src/desktopMain/resources/icon.icns"))
      }

      windows {
        menuGroup = "Vibits"
        upgradeUuid = "18159995-d967-4CD2-8885-77BFB7EE7B8B"
        iconFile.set(project.file("src/desktopMain/resources/icon.ico"))
      }
    }
  }
}

tasks.withType<Test>().configureEach {
  tasks
    .named<JavaExec>("run")
    .get()
    .systemProperties["vibits.env"]
    ?.let { systemProperty("vibits.env.of.run", it) }
}

tasks.withType<AbstractRunDistributableTask>().configureEach {
  doFirst { throw GradleException("The package works on the stores of the installed app, use :app:desktop:run") }
}

tasks.withType<JavaExec>().configureEach {
  val vibitsEnv = providers.systemProperty("vibits.env").getOrElse("dev")
  require(vibitsEnv.trim().lowercase() !in setOf("", "prod")) {
    "vibits.env='$vibitsEnv': a run from sources must not use the production storage"
  }
  systemProperty("vibits.env", vibitsEnv)
  systemProperty("vibits.version", appVersion)
  if (org.gradle.internal.os.OperatingSystem
      .current()
      .isMacOsX
  ) {
    val dockIcon = "-Xdock:icon=${project.file("src/desktopMain/resources/icon_dock.png").absolutePath}"
    // Compose assigns jvmArgs later, with its own icon; argument providers come after them and win.
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf(dockIcon) })
  }
}
