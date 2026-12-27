package com.aether.files.apk

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkInspectorAndInstallerTest {
    @Test
    fun dangerousPermissionCatalogFlagsExpectedPermissions() {
        assertTrue(DangerousPermissionCatalog.isDangerous("android.permission.CAMERA"))
        assertTrue(DangerousPermissionCatalog.isDangerous("android.permission.MANAGE_EXTERNAL_STORAGE"))
        assertTrue(DangerousPermissionCatalog.isDangerous("android.permission.REQUEST_INSTALL_PACKAGES"))
        assertFalse(DangerousPermissionCatalog.isDangerous("android.permission.INTERNET"))
        assertEquals("相機", DangerousPermissionCatalog.descriptionZh("android.permission.CAMERA"))
    }

    @Test
    fun splitApkSelectorPicksBaseMatchingAbiLanguageAndObb() {
        val entries = listOf(
            "base.apk" to 50_000_000L,
            "split_config.arm64_v8a.apk" to 12_000_000L,
            "split_config.armeabi_v7a.apk" to 10_000_000L,
            "split_config.zh.apk" to 2_000_000L,
            "split_config.fr.apk" to 2_000_000L,
            "split_config.xxhdpi.apk" to 4_000_000L,
            "Android/obb/com.example.game/main.1.com.example.game.obb" to 100_000_000L
        )
        val result = SplitApkSelector.classifyAndRecommend(
            entryNamesWithSizes = entries,
            supportedAbis = arrayOf("arm64-v8a"),
            deviceLanguage = "zh-TW"
        )
        val byName = result.associateBy { it.entryName }
        assertTrue(byName.getValue("base.apk").isBase)
        assertTrue(byName.getValue("base.apk").recommended)
        assertTrue(byName.getValue("split_config.arm64_v8a.apk").recommended)
        assertFalse(byName.getValue("split_config.armeabi_v7a.apk").recommended)
        assertTrue(byName.getValue("split_config.zh.apk").recommended)
        assertFalse(byName.getValue("split_config.fr.apk").recommended)
        assertTrue(byName.getValue("split_config.xxhdpi.apk").recommended)
        assertTrue(byName.getValue("Android/obb/com.example.game/main.1.com.example.game.obb").isObb)
        assertEquals("com.example.game", byName.getValue("Android/obb/com.example.game/main.1.com.example.game.obb").obbPackageDir)
    }

    @Test
    fun errorMapperProducesTraditionalChineseExplanations() {
        assertTrue(ApkInstallErrorMapper.explain(-1, "INSTALL_FAILED_UPDATE_INCOMPATIBLE").contains("簽章衝突"))
        assertTrue(ApkInstallErrorMapper.explain(-1, "INSTALL_FAILED_VERSION_DOWNGRADE").contains("降版"))
        assertTrue(ApkInstallErrorMapper.explain(PackageInstaller.STATUS_FAILURE_STORAGE, "").contains("空間不足"))
        assertTrue(ApkInstallErrorMapper.explain(PackageInstaller.STATUS_FAILURE_INVALID, "").contains("解析錯誤"))
        assertTrue(ApkInstallErrorMapper.explain(-1, "INSTALL_FAILED_NO_MATCHING_ABIS").contains("ABI"))
        assertTrue(ApkInstallErrorMapper.explain(PackageInstaller.STATUS_FAILURE_ABORTED, "").contains("取消"))
    }
}
