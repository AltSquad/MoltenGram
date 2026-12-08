plugins {
    `kotlin-dsl`
}

gradlePlugin {
    plugins {
        register("lottiePreParser") {
            id = "org.telegram.lottie-meta"
            implementationClass = "org.telegram.lottie.LottieMetaPlugin"
        }
        register("schemeTests") {
            id = "org.telegram.scheme-tests"
            implementationClass = "org.telegram.schemetests.SchemeTestsPlugin" 
        }
    }
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    incremental = false
}

dependencies {
    implementation(gradleApi())
    implementation("com.android.tools.build:gradle:9.5.2")
    implementation("com.google.code.gson:gson:2.14.0")
}
