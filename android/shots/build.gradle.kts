// Draws the app's real screens on the laptop. Used for pictures and tap tests; nothing from here goes into the app.
plugins { id("org.jetbrains.kotlin.jvm"); id("org.jetbrains.kotlin.plugin.compose"); application }
kotlin { jvmToolchain(21); compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }; sourceSets["main"].kotlin.srcDir("../ui/src/kotlin") }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
val cmp = "1.13.0"
dependencies {
    implementation(project(":core"))
    implementation("org.json:json:20260814")
    implementation("org.jetbrains.compose.ui:ui-desktop:$cmp")
    implementation("org.jetbrains.compose.foundation:foundation-desktop:$cmp")
    implementation("org.jetbrains.compose.runtime:runtime-desktop:$cmp")
    runtimeOnly("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:0.156.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.compose.ui:ui-test-desktop:$cmp")
}
configurations.all { exclude(group = "org.jetbrains.skiko", module = "skiko-awt-runtime-all") }
application { mainClass = "io.github.subhadeeproy3902.speakforme.shots.ShotsKt" }
tasks.test { jvmArgs("-Djava.awt.headless=true"); workingDir = rootDir; maxParallelForks = 2; maxHeapSize = "1g"; testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.SHORT } }
tasks.named<JavaExec>("run") { jvmArgs("-Djava.awt.headless=true"); workingDir = rootDir }
