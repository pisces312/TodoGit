@file:OptIn(ExperimentalKotlinGradlePluginApi::class)

import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose.compiler)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
}

val appVersionCode: Int by extra
val appVersionName: String by extra

kotlin {
    applyDefaultHierarchyTemplate()
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            freeCompilerArgs.addAll("-P", "plugin:org.jetbrains.kotlin.parcelize:additionalAnnotation=com.pisces312.todogit.CommonParcelize")
        }
    }
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(libs.versions.jdk.get()))
        }
    }
    sourceSets {
        val jvmCommonMain by creating {
            dependsOn(commonMain.get())
        }
        androidMain {
            dependsOn(jvmCommonMain)
            dependencies {
                implementation(libs.androidx.activity.compose)
                implementation(libs.androidx.sqlite)
                implementation(libs.androidx.ui.tooling.preview.android)
                implementation(libs.bitfire.ical4android.get().toString()) {
                    exclude(group = "commons-logging")
                    exclude(group = "org.json", module = "json")
                    exclude(group = "org.codehaus.groovy", module = "groovy")
                    exclude(group = "org.codehaus.groovy", module = "groovy-dateutil")
                    exclude(group = "org.slf4j", module = "slf4j-jdk14")
                }
                implementation(libs.persistent.cookiejar)
                implementation(libs.pebblekit)
                implementation(libs.dmfs.opentasks.provider.get().toString()) {
                    exclude("com.github.tasks.opentasks", "opentasks-contract")
                }
                implementation(libs.dmfs.rfc5545.datetime)
                implementation(libs.dmfs.recur)
                implementation(libs.dmfs.jems)
            }
        }
        jvmMain {
            dependsOn(jvmCommonMain)
            dependencies {
                implementation(libs.xpp3)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        val jvmTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.mockito.kotlin)
                implementation(libs.androidx.room3)
                implementation(libs.androidx.sqlite)
                implementation(libs.okhttp.mockwebserver)
            }
        }
        val androidUnitTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.robolectric)
                implementation(libs.mockito.kotlin)
                implementation(libs.androidx.room3)
                implementation(libs.androidx.sqlite)
            }
        }
        jvmCommonMain.dependencies {
            api(libs.ical4j)
            api(libs.google.api.tasks)
            api(libs.okhttp)
            implementation(libs.ktor.client.okhttp)
            compileOnly(libs.slf4j.api)
            compileOnly(libs.xpp3)
        }
        commonMain.dependencies {
            api(projects.cert4android)
            implementation(projects.data)
            implementation(libs.androidx.sqlite)
            api(libs.okio)
            api(libs.dav4kmp)
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.content.negotiation)
            implementation(libs.ktor.serialization)
            api(compose.components.resources)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.runtime)
            implementation(libs.jetbrains.compose.ui.tooling.preview)
            implementation(libs.confettikit)
            implementation(libs.androidx.datastore)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.kermit)
            api(libs.kotlinx.datetime)
            implementation(libs.kotlinx.immutable)
            implementation(libs.kotlinx.serialization)
            implementation(libs.material.kolor)
            implementation(libs.qrose)
        }
    }
    tasks.register("testClasses")
}

fun registerBuildConfig(objectName: String) = tasks.register("generate${objectName}") {
    val outputDir = layout.buildDirectory.dir("generated/${objectName}")
    val versionCode = appVersionCode
    val versionName = appVersionName
    val applicationId = libs.versions.applicationId.get()
    val tasks_dev_url: String? by project
    val devUrl = tasks_dev_url ?: ""
    val debug = providers.gradleProperty("release")
        .map { it.isNotEmpty() && !it.toBoolean() }
        .orElse(true)
    inputs.property("versionCode", versionCode)
    inputs.property("versionName", versionName)
    inputs.property("applicationId", applicationId)
    inputs.property("devUrl", devUrl)
    inputs.property("debug", debug)
    outputs.dir(outputDir)
    doLast {
        outputDir.get().asFile.resolve("${objectName}.kt").apply {
            parentFile.mkdirs()
            writeText("""
                |package com.pisces312.todogit.kmp
                |
                |object $objectName {
                |    const val VERSION_CODE = $versionCode
                |    const val VERSION_NAME = "$versionName"
                |    const val APPLICATION_ID = "$applicationId"
                |    const val DEV_URL = "$devUrl"
                |    const val DEBUG = ${debug.get()}
                |}
            """.trimMargin())
        }
    }
}

val generateJvmBuildConfig = registerBuildConfig("JvmBuildConfig")

kotlin.sourceSets.named("jvmMain") {
    kotlin.srcDir(generateJvmBuildConfig)
}

val prepareCommonComposeResources = tasks.register<Sync>("prepareCommonComposeResources") {
    into(layout.buildDirectory.dir("generated/commonComposeResources"))
    from(layout.projectDirectory.dir("src/commonMain/composeResources"))
    into("files") {
        from(rootProject.layout.projectDirectory.file("LICENSE")) { rename { "gpl-3.0.txt" } }
        from(rootProject.layout.projectDirectory.file("NOTICE")) { rename { "notice.txt" } }
        from(rootProject.layout.projectDirectory.file("cert4android/LICENSE")) { rename { "mpl-2.0.txt" } }
    }
}

compose.resources {
    publicResClass = true
    generateResClass = always
    customDirectory("commonMain", layout.dir(prepareCommonComposeResources.map { it.destinationDir }))
}

android {
    namespace = "com.pisces312.todogit.kmp"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        buildConfigField("int", "VERSION_CODE", "$appVersionCode")
        buildConfigField("String", "VERSION_NAME", "\"$appVersionName\"")
        buildConfigField("String", "APPLICATION_ID", "\"${libs.versions.applicationId.get()}\"")
        val tasks_dev_url: String? by project
        buildConfigField("String", "DEV_URL", "\"${tasks_dev_url ?: ""}\"")
    }

    buildTypes {
        debug {
            // library modules never get the app's applicationIdSuffix, so mirror it here or the
            // debug provider authority/permissions won't match the merged manifest
            buildConfigField("String", "APPLICATION_ID", "\"${libs.versions.applicationId.get()}.debug\"")
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/*.kotlin_module",
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
            )
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    dependencies {
        coreLibraryDesugaring(libs.desugar.jdk.libs)
        debugImplementation(compose.uiTooling)
    }
}
