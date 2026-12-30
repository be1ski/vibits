plugins {
  id("vibits.kmp.library")
  id("vibits.buildconfig")
}

generatedConfig {
  field("APP_VERSION", providers.gradleProperty("appVersion").getOrElse("dev"))
  field("RELEASES_URL", providers.environmentVariable("CHANGELOG_RELEASES_URL").getOrElse(""))
}
