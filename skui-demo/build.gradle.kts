plugins {
    id("skui.java-conventions")
    application
}

dependencies {
    implementation(project(":skui-core"))
    implementation(project(":skui-platform-headless"))
    implementation(project(":skui-platform-wayland"))
}

application {
    mainClass = "dev.skui.demo.WindowDemo"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}

tasks.register<JavaExec>("snapshot") {
    group = "application"
    description = "Renders the phase-0 mock UI headlessly to build/skui-phase0.png"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "dev.skui.demo.HeadlessSnapshotDemo"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    workingDir = rootProject.projectDir
}
