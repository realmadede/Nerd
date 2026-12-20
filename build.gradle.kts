plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}

subprojects {
    plugins.withType<JavaBasePlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain {
                languageVersion.set(JavaLanguageVersion.of(17))
            }
        }
    }
    tasks.withType<JavaCompile>().configureEach {
        val toolchains = project.extensions.findByType<JavaToolchainService>()
        if (toolchains != null) {
            javaCompiler.set(
                toolchains.compilerFor {
                    languageVersion.set(JavaLanguageVersion.of(17))
                }
            )
        }
    }
}
