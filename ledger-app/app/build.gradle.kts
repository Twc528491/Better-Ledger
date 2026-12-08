plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/*
 * 正式签名：从用户级 ~/.gradle/gradle.properties（或同名的 ORG_GRADLE_PROJECT_* 环境变量）读取，
 * 密钥文件与密码都不进仓库。四项都配置时 release 包用正式密钥签名；一项都没有时退回本机 debug 签名，
 * 这样的包只能全新安装，不能覆盖升级用正式密钥签名的版本。
 */
val releaseSigningKeys = listOf(
    "BETTER_LEDGER_STORE_FILE",
    "BETTER_LEDGER_STORE_PASSWORD",
    "BETTER_LEDGER_KEY_ALIAS",
    "BETTER_LEDGER_KEY_PASSWORD",
)
val releaseSigningValues = releaseSigningKeys.associateWith { key ->
    providers.gradleProperty(key).orNull?.takeIf { it.isNotBlank() }
}
val releaseSigning: Map<String, String>? = when (releaseSigningValues.values.count { it != null }) {
    0 -> null
    releaseSigningKeys.size -> releaseSigningValues.mapValues { it.value!! }
    else -> throw GradleException(
        "正式签名配置不完整，缺少：" +
            releaseSigningValues.filterValues { it == null }.keys.joinToString() +
            "（见 README「正式签名」）",
    )
}
if (releaseSigning == null && gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }) {
    logger.warn(
        "未配置正式签名（BETTER_LEDGER_*），release 包改用本机 debug 签名：" +
            "只能全新安装，不能覆盖升级正式版。见 README「正式签名」。",
    )
}

android {
    namespace = "io.github.twc528491.betterledger"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.twc528491.betterledger"
        minSdk = 26
        targetSdk = 36
        versionCode = 17
        versionName = "0.6.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = file(releaseSigning.getValue("BETTER_LEDGER_STORE_FILE"))
                storePassword = releaseSigning.getValue("BETTER_LEDGER_STORE_PASSWORD")
                keyAlias = releaseSigning.getValue("BETTER_LEDGER_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("BETTER_LEDGER_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // 与正式版并存：跑仪器测试不会覆盖或卸载日常使用的 App。
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 有正式签名配置就用正式密钥；否则退回 debug 签名（见文件开头说明）。
            signingConfig = signingConfigs.getByName(if (releaseSigning != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // 生成 locales_config，Android 13+ 系统“应用语言”设置中可直接切换。
        generateLocaleConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    sourceSets {
        // MigrationTestHelper 读取导出的 Room Schema
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    // Room schema export for migration tests.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
