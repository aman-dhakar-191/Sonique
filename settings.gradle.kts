pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // InnerTubeX (YouTube Music API and stream extraction) and its QuackJS cipher backend.
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.MetrolistGroup.innertubex")
                includeGroup("com.github.MetrolistGroup.quackjs")
            }
        }
        // Agent Tools SDK: the .aar attached to each github.com/aman-dhakar-191/AgentBridge release
        ivy("https://github.com/aman-dhakar-191/AgentBridge/releases/download/") {
            patternLayout { artifact("v[revision]/[artifact]-[revision].[ext]") }
            metadataSources { artifact() }
            content { includeGroup("aman-dhakar-191") }
        }
    }
}
rootProject.name = "Sonique"
include(":app")
