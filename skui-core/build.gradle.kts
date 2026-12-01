plugins { id("skui.java-conventions") }

dependencies {
    api(project(":skui-render"))
    testImplementation(project(":skui-platform-headless"))
}
