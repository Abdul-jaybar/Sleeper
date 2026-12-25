// Draws every Sleeper screen to a PNG on a computer, with no phone, emulator or Android SDK.
//   gradle -p android/tools/preview run --args="out-folder [screen-name]"
plugins { kotlin("jvm") version "1.9.22"; application }
val cv = "1.5.12"
dependencies {
    listOf("runtime:runtime", "ui:ui", "foundation:foundation", "animation:animation").forEach { implementation("org.jetbrains.compose.$it-desktop:$cv") }
    implementation("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:0.7.85.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    kotlinCompilerPluginClasspath("org.jetbrains.compose.compiler:compiler:1.5.8")
}
sourceSets.main { kotlin.srcDirs("../../app/src/main/java/app/sleeper/core", "../../app/src/main/java/app/sleeper/design", "../../app/src/main/java/app/sleeper/screens") }
kotlin { jvmToolchain(21) }
application { mainClass.set("PreviewKt") }
