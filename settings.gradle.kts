pluginManagement {
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositories { mavenCentral() }
}

rootProject.name = "skui"

include(
    "skui-platform-api",
    "skui-platform-headless",
    "skui-platform-linux",
    "skui-platform-wayland",
    "skui-render",
    "skui-core",
    "skui-demo",
)
