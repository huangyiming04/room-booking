import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktlint) apply false
}

val ktlintVersion = libs.versions.ktlint.get()
val jacocoVersion = libs.versions.jacoco.get()

// Coverage ratchets: these are the measured line-coverage floors at the time of
// writing. Raise them when coverage improves; never lower them.
val coverageFloors =
    mapOf(
        "domain" to "0.56".toBigDecimal(),
        "service" to "0.57".toBigDecimal(),
        "cli" to "0.44".toBigDecimal(),
    )

allprojects {
    group = "roombooking"
    version = "0.1.0"
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "jacoco")

    extensions.configure<KotlinJvmProjectExtension> {
        jvmToolchain(25)
        compilerOptions {
            allWarningsAsErrors.set(true)
        }
    }

    extensions.configure<KtlintExtension> {
        version.set(ktlintVersion)
    }

    configure<JacocoPluginExtension> {
        toolVersion = jacocoVersion
    }

    dependencyLocking {
        lockAllConfigurations()
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging {
            events("passed", "skipped", "failed")
            exceptionFormat = TestExceptionFormat.FULL
        }
    }

    tasks.withType<JacocoReport>().configureEach {
        dependsOn(tasks.withType<Test>())
        reports {
            xml.required.set(true)
            html.required.set(true)
        }
    }

    tasks.withType<JacocoCoverageVerification>().configureEach {
        dependsOn(tasks.withType<Test>())
        violationRules {
            rule {
                limit {
                    counter = "LINE"
                    minimum = coverageFloors[project.name] ?: "0.0".toBigDecimal()
                }
            }
        }
    }

    tasks.named("check") {
        dependsOn(tasks.withType<JacocoCoverageVerification>())
        dependsOn(tasks.withType<JacocoReport>())
    }
}
