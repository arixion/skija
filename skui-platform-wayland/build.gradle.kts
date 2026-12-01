plugins { id("skui.java-conventions") }

dependencies {
    api(project(":skui-platform-api"))
    implementation(project(":skui-platform-linux"))
}
