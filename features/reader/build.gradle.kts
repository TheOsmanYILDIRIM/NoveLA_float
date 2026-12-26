plugins {
    alias(libs.plugins.noveldokusha.android.library)
    alias(libs.plugins.noveldokusha.android.compose)
}

android {
    namespace = "my.noveldokusha.reader"
    defaultConfig { testInstrumentationRunnerArguments["clearPackageData"] = "false" }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation(projects.core)
    implementation(projects.coreui)
    implementation(projects.data)
    implementation(projects.scraper)
    implementation(projects.features.settings)
    implementation(projects.navigation)
    implementation(projects.tooling.localDatabase)
    implementation(projects.tooling.textToSpeech)
    implementation(projects.tooling.textTranslator.domain)
    implementation(projects.networking)

    implementation(libs.material)
    implementation(libs.androidx.media)
    implementation(libs.compose.androidx.material.icons.extended)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.compose.androidx.activity)
    implementation(libs.compose.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.compose.material3.android)
    implementation(libs.coil)
    implementation(libs.compose.coil)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.timber)

    // Kotlin reflection for dynamic batch translator lookup
    implementation(kotlin("reflect"))

    // Debug/instrumentation only: no additions to the release APK.
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.androidx.ui.test.junit4)
    androidTestImplementation(libs.test.androidx.core.ktx)
    androidTestImplementation(libs.test.androidx.junit.ktx)
    androidTestImplementation(libs.test.androidx.runner)
    androidTestUtil(libs.test.androidx.orchestrator)

    testImplementation(libs.test.junit)
    testImplementation(libs.test.mockito.kotlin)
    testImplementation(libs.kotlinx.coroutines.test)
}
