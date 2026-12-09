pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// karoo-ext se publica en GitHub Packages, que siempre pide autenticación (aunque el paquete es público).
// En GitHub Actions se usan las variables GPR_USER / GPR_KEY (el propio GITHUB_TOKEN del flujo).
// En local, añade gpr.user y gpr.key (token con permiso read:packages) a local.properties.
fun localProperty(key: String): String? {
    val file = File(rootDir, "local.properties")
    if (!file.isFile) return null
    val props = java.util.Properties()
    file.inputStream().use { props.load(it) }
    return props.getProperty(key)
}

val gprUser: String? = System.getenv("GPR_USER") ?: localProperty("gpr.user")
val gprKey: String? = System.getenv("GPR_KEY") ?: localProperty("gpr.key")

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://maven.pkg.github.com/hammerheadnav/karoo-ext")
            credentials {
                username = gprUser
                password = gprKey
            }
        }
    }
}

rootProject.name = "Karoo Dinamicas"
include(":app")
