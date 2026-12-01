plugins { id("skui.java-conventions") }

dependencies {
    api(project(":skui-platform-api"))
    api(libs.skija.shared)
    runtimeOnly(libs.skija.linux.x64)
}

dependencies {
    testImplementation(project(":skui-platform-headless"))
}
