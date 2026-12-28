import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Everything that needs no Android: talking to the servers, and lyrics. So it can be tested on any computer.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api("com.squareup.okhttp3:okhttp:4.12.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

tasks.withType<Test>().configureEach {
    // Real servers to test against, given as address|name|password with ; between them. Without it those tests are skipped.
    environment("MVINYL_TEST_SERVERS", providers.environmentVariable("MVINYL_TEST_SERVERS").getOrElse(""))
}
