package com.aether.files.update

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.aether.files.data.FileRepository
import com.aether.files.data.TrashRepository
import com.aether.files.data.UserPreferences
import com.aether.files.data.UserPreferencesRepository
import com.aether.files.ui.AetherFilesViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppUpdateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val officialCert =
        "656d44f0f6af72391b44dd34c17b668e23b69eabd0e08b802564f98ea88f0967"
    private val attackerCert = "f".repeat(64)

    private class FakePrefsRepo(
        private val initial: UserPreferences
    ) : UserPreferencesRepository(null) {
        var lastCheckSaved: Long? = null
        var lastAutoCheckSaved: Boolean? = null

        override val preferencesFlow: Flow<UserPreferences>
            get() = flowOf(initial)

        override suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
            lastCheckSaved = epochMs
        }

        override suspend fun setAutoCheckUpdates(enabled: Boolean) {
            lastAutoCheckSaved = enabled
        }

        override suspend fun markLegacyDemoCleaned() = Unit
    }

    private class FakeAppUpdater(
        var checkResult: UpdateCheckResult,
        var downloadResult: UpdateDownloadProgress? = null,
        var canInstall: Boolean = true,
        var openSettingsSuccess: Boolean = true
    ) : AppUpdater {
        var checkCalls = 0
        var downloadCalls = 0
        var launchCalls = 0
        var openSettingsCalls = 0

        override suspend fun checkLatestRelease(currentVersionName: String): UpdateCheckResult {
            checkCalls++
            return checkResult
        }

        override suspend fun downloadAndVerify(
            release: ReleaseInfo,
            currentVersionCode: Long,
            onProgress: (UpdateDownloadProgress) -> Unit
        ): UpdateDownloadProgress {
            downloadCalls++
            onProgress(UpdateDownloadProgress.Downloading(50, 500L, 1000L))
            onProgress(UpdateDownloadProgress.Verifying)
            return downloadResult ?: UpdateDownloadProgress.Verified(
                apkPath = "/cache/apk_updates/AetherFiles-${release.versionName}.apk",
                sha256 = "a".repeat(64),
                certSha256 = "656d44f0f6af72391b44dd34c17b668e23b69eabd0e08b802564f98ea88f0967"
            )
        }

        override fun canRequestPackageInstalls(): Boolean = canInstall

        override fun launchInstaller(apkPath: String): InstallerLaunchResult {
            launchCalls++
            return InstallerLaunchResult(success = true)
        }

        override fun openUnknownSourcesSettings(): InstallerLaunchResult {
            openSettingsCalls++
            return InstallerLaunchResult(
                success = openSettingsSuccess,
                errorMessage = if (openSettingsSuccess) null else "無法開啟設定頁"
            )
        }
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun sampleRelease(tag: String = "v0.1.2"): ReleaseInfo = ReleaseInfo(
        tagName = tag,
        versionName = tag.removePrefix("v"),
        title = "AetherFiles $tag",
        releaseNotes = "## 新功能\n- 支援 App 內自動更新",
        releaseNotesSummary = "## 新功能\n- 支援 App 內自動更新",
        htmlUrl = "https://github.com/hankyleisplay/AetherFiles/releases/tag/$tag",
        apkAssetName = "AetherFiles-$tag-release.apk",
        apkDownloadUrl = "https://github.com/hankyleisplay/AetherFiles/releases/download/$tag/AetherFiles-$tag-release.apk",
        apkSizeBytes = 3_500_000L,
        checksumsDownloadUrl = "https://github.com/hankyleisplay/AetherFiles/releases/download/$tag/SHA256SUMS.txt"
    )

    @Test
    fun versionComparator_handlesStandardTagsAndPrereleases() {
        assertTrue(AppVersionComparator.isNewer("v0.1.2", "0.1.1"))
        assertTrue(AppVersionComparator.isNewer("V1.0.0", "0.9.9"))
        assertFalse(AppVersionComparator.isNewer("v0.1.2", "0.1.2"))
        assertFalse(AppVersionComparator.isNewer("v0.1.1", "0.1.2"))
        assertTrue(AppVersionComparator.isNewer("v0.1.2", "0.1.2-rc1"))
        assertFalse(AppVersionComparator.isNewer("v0.1.2-rc1", "0.1.2"))
        assertFalse(AppVersionComparator.isNewer("not-a-version", "0.1.1"))
    }

    @Test
    fun urlPolicy_enforcesStrictHttpsGitHubAllowlist() {
        assertTrue(UpdateUrlPolicy.isAllowedApiUrl("https://api.github.com/repos/hankyleisplay/AetherFiles/releases/latest"))
        assertFalse(UpdateUrlPolicy.isAllowedApiUrl("http://api.github.com/repos/hankyleisplay/AetherFiles/releases/latest"))
        assertFalse(UpdateUrlPolicy.isAllowedApiUrl("https://github.com/hankyleisplay/AetherFiles/releases/latest"))
        assertFalse(UpdateUrlPolicy.isAllowedApiUrl("https://api.github.com.evil.com/latest"))

        assertTrue(UpdateUrlPolicy.isAllowedDownloadUrl("https://github.com/hankyleisplay/AetherFiles/releases/download/v0.1.2/AetherFiles-v0.1.2-release.apk"))
        assertTrue(UpdateUrlPolicy.isAllowedDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))
        assertTrue(UpdateUrlPolicy.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/github-production-release-asset/123"))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("http://github.com/hankyleisplay/AetherFiles/releases/download/v0.1.2/app.apk"))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("https://raw.githubusercontent.com/hankyleisplay/AetherFiles/main/app.apk"))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("https://evil.example.com/AetherFiles.apk"))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("https://github.com.evil.com/AetherFiles.apk"))
    }

    @Test
    fun releaseParser_extractsAssetsRejectsDraftPrereleaseAndUntrustedUrls() {
        val json = """
            {
              "tag_name": "v0.1.2",
              "name": "AetherFiles v0.1.2",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/hankyleisplay/AetherFiles/releases/tag/v0.1.2",
              "body": "## 新功能\n- 所有檔案存取\n\n\n- App 內自動更新",
              "assets": [
                {
                  "name": "AetherFiles-v0.1.2-release.apk",
                  "size": 3484881,
                  "browser_download_url": "https://github.com/hankyleisplay/AetherFiles/releases/download/v0.1.2/AetherFiles-v0.1.2-release.apk"
                },
                {
                  "name": "SHA256SUMS.txt",
                  "size": 97,
                  "browser_download_url": "https://github.com/hankyleisplay/AetherFiles/releases/download/v0.1.2/SHA256SUMS.txt"
                }
              ]
            }
        """.trimIndent()

        val release = GitHubReleaseParser.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("v0.1.2", release!!.tagName)
        assertEquals("0.1.2", release.versionName)
        assertEquals("AetherFiles-v0.1.2-release.apk", release.apkAssetName)
        assertEquals(3484881L, release.apkSizeBytes)
        assertNotNull(release.checksumsDownloadUrl)
        assertTrue(release.releaseNotesSummary.contains("App 內自動更新"))

        assertTrue(AppVersionComparator.isNewer(release.tagName, "0.1.1"))
        assertFalse(AppVersionComparator.isNewer(release.tagName, "0.1.2"))

        assertNull(GitHubReleaseParser.parseLatestRelease(json.replace("\"draft\": false", "\"draft\": true")))
        assertNull(GitHubReleaseParser.parseLatestRelease(json.replace("\"prerelease\": false", "\"prerelease\": true")))
        assertNull(GitHubReleaseParser.parseLatestRelease(json.replace("https://github.com/", "https://evil.example.com/")))
        assertNull(GitHubReleaseParser.parseLatestRelease("{invalid"))
    }

    @Test
    fun sha256SumsParser_parsesStandardAndBinaryStarEntries() {
        val digest = "d29403e374dec0fe5205d05f9bd25ac399b7f7c55bb79cad3b10a5132ccc9123"
        val sums = "${digest.uppercase()}  *./AetherFiles-v0.1.2-release.apk\n"
        assertEquals(digest, Sha256SumsParser.findDigestForAsset(sums, "AetherFiles-v0.1.2-release.apk"))
        assertNull(Sha256SumsParser.findDigestForAsset(sums, "Other.apk"))
    }

    @Test
    fun verifyApkMetadata_validatesAllFourChecksAndDeletesFileOnEveryFailure() {
        fun makeApk(name: String, content: String = "fake apk bytes"): Pair<File, String> {
            val file = tempFolder.newFile(name).apply { writeText(content) }
            val sha = AppUpdateVerifier.computeFileSha256(file)
            return file to sha
        }

        // 1. Happy path: SHA-256, packageName, versionCode > current, cert fingerprint all match
        val (validFile, validSha) = makeApk("valid.apk")
        val ok = AppUpdateVerifier.verifyApkMetadata(
            apkFile = validFile,
            expectedSha256 = validSha,
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.aether.files", 4L, listOf(officialCert)) }
        )
        assertTrue(ok is ApkVerificationResult.Valid)
        assertTrue(validFile.exists())

        // 2. SHA-256 mismatch -> abort & delete
        val (badShaFile, _) = makeApk("bad_sha.apk")
        val badShaRes = AppUpdateVerifier.verifyApkMetadata(
            apkFile = badShaFile,
            expectedSha256 = "0".repeat(64),
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.aether.files", 4L, listOf(officialCert)) }
        )
        assertTrue(badShaRes is ApkVerificationResult.Invalid)
        assertTrue((badShaRes as ApkVerificationResult.Invalid).reason.contains("SHA-256"))
        assertFalse(badShaFile.exists())

        // 3. Package name mismatch -> abort & delete
        val (badPkgFile, badPkgSha) = makeApk("bad_pkg.apk")
        val badPkgRes = AppUpdateVerifier.verifyApkMetadata(
            apkFile = badPkgFile,
            expectedSha256 = badPkgSha,
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.evil.spoof", 4L, listOf(officialCert)) }
        )
        assertTrue(badPkgRes is ApkVerificationResult.Invalid)
        assertTrue((badPkgRes as ApkVerificationResult.Invalid).reason.contains("套件名稱"))
        assertFalse(badPkgFile.exists())

        // 4a. Downgrade (versionCode < current) -> abort & delete
        val (downgradeFile, downgradeSha) = makeApk("downgrade.apk")
        val downgradeRes = AppUpdateVerifier.verifyApkMetadata(
            apkFile = downgradeFile,
            expectedSha256 = downgradeSha,
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.aether.files", 2L, listOf(officialCert)) }
        )
        assertTrue(downgradeRes is ApkVerificationResult.Invalid)
        assertTrue((downgradeRes as ApkVerificationResult.Invalid).reason.contains("版本代碼"))
        assertFalse(downgradeFile.exists())

        // 4b. Equal versionCode (not strictly greater) -> abort & delete
        val (sameVerFile, sameVerSha) = makeApk("same_ver.apk")
        val sameVerRes = AppUpdateVerifier.verifyApkMetadata(
            apkFile = sameVerFile,
            expectedSha256 = sameVerSha,
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.aether.files", 3L, listOf(officialCert)) }
        )
        assertTrue(sameVerRes is ApkVerificationResult.Invalid)
        assertTrue((sameVerRes as ApkVerificationResult.Invalid).reason.contains("版本代碼"))
        assertFalse(sameVerFile.exists())

        // 5a. Signing cert mismatch -> abort & delete
        val (badCertFile, badCertSha) = makeApk("bad_cert.apk")
        val badCertRes = AppUpdateVerifier.verifyApkMetadata(
            apkFile = badCertFile,
            expectedSha256 = badCertSha,
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.aether.files", 4L, listOf(attackerCert)) }
        )
        assertTrue(badCertRes is ApkVerificationResult.Invalid)
        assertTrue((badCertRes as ApkVerificationResult.Invalid).reason.contains("簽章憑證"))
        assertFalse(badCertFile.exists())

        // 5b. Extra unknown signer -> abort & delete
        val (extraCertFile, extraCertSha) = makeApk("extra_cert.apk")
        val extraCertRes = AppUpdateVerifier.verifyApkMetadata(
            apkFile = extraCertFile,
            expectedSha256 = extraCertSha,
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.aether.files", 4L, listOf(officialCert, attackerCert)) }
        )
        assertTrue(extraCertRes is ApkVerificationResult.Invalid)
        assertTrue((extraCertRes as ApkVerificationResult.Invalid).reason.contains("簽章憑證"))
        assertFalse(extraCertFile.exists())

        // 5c. Empty cert list -> abort & delete
        val (emptyCertFile, emptyCertSha) = makeApk("empty_cert.apk")
        val emptyCertRes = AppUpdateVerifier.verifyApkMetadata(
            apkFile = emptyCertFile,
            expectedSha256 = emptyCertSha,
            expectedPackageName = "com.aether.files",
            currentVersionCode = 3L,
            currentSigningCertSha256s = listOf(officialCert),
            archiveInspector = { ApkMetadata("com.aether.files", 4L, emptyList()) }
        )
        assertTrue(emptyCertRes is ApkVerificationResult.Invalid)
        assertFalse(emptyCertFile.exists())
    }

    @Test
    fun viewModel_autoCheckRespectsToggle24HourThrottleAndSilentOfflineFailure() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val now = 1_800_000_000_000L
        val release = sampleRelease("v0.1.2")

        // Auto-check disabled -> skips startup check
        val disabledUpdater = FakeAppUpdater(UpdateCheckResult.UpdateAvailable(release))
        val disabledVm = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(tempFolder.newFolder("u1_trash"))),
            preferencesRepository = FakePrefsRepo(UserPreferences(hasCleanedLegacyDemo = true, autoCheckUpdates = false)),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            legacyDemoCleaner = { 0 },
            appUpdater = disabledUpdater,
            currentVersionName = "0.1.1",
            currentVersionCode = 2L,
            clockEpochMs = { now }
        )
        awaitCondition { disabledVm.uiState.value.isBootstrapped }
        assertEquals(0, disabledUpdater.checkCalls)

        // Within 24h window -> skips startup check
        val throttledUpdater = FakeAppUpdater(UpdateCheckResult.UpdateAvailable(release))
        val throttledVm = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(tempFolder.newFolder("u2_trash"))),
            preferencesRepository = FakePrefsRepo(
                UserPreferences(hasCleanedLegacyDemo = true, autoCheckUpdates = true, lastUpdateCheckEpochMs = now - 60_000L)
            ),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            legacyDemoCleaner = { 0 },
            appUpdater = throttledUpdater,
            currentVersionName = "0.1.1",
            currentVersionCode = 2L,
            clockEpochMs = { now }
        )
        awaitCondition { throttledVm.uiState.value.isBootstrapped }
        assertEquals(0, throttledUpdater.checkCalls)

        // Offline startup failure -> strictly silent (no startup warning, no error feedback)
        val offlineUpdater = FakeAppUpdater(UpdateCheckResult.Failed("目前無法連線至 GitHub"))
        val offlineVm = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(tempFolder.newFolder("u3_trash"))),
            preferencesRepository = FakePrefsRepo(
                UserPreferences(hasCleanedLegacyDemo = true, autoCheckUpdates = true, lastUpdateCheckEpochMs = 0L)
            ),
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            legacyDemoCleaner = { 0 },
            appUpdater = offlineUpdater,
            currentVersionName = "0.1.1",
            currentVersionCode = 2L,
            clockEpochMs = { now }
        )
        awaitCondition { offlineVm.uiState.value.isBootstrapped && offlineUpdater.checkCalls == 1 && !offlineVm.uiState.value.updateState.isChecking }
        assertEquals(1, offlineUpdater.checkCalls)
        assertNull(offlineVm.uiState.value.startupWarningMessage)
        assertEquals(UpdateStatusFeedback.Idle, offlineVm.uiState.value.updateState.statusFeedback)

        // Due startup check finds v0.1.2 from v0.1.1 -> saves timestamp, shows banner, never auto-downloads
        val prefsRepo = FakePrefsRepo(
            UserPreferences(hasCleanedLegacyDemo = true, autoCheckUpdates = true, lastUpdateCheckEpochMs = 0L)
        )
        val dueUpdater = FakeAppUpdater(UpdateCheckResult.UpdateAvailable(release))
        val dueVm = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(tempFolder.newFolder("u4_trash"))),
            preferencesRepository = prefsRepo,
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            legacyDemoCleaner = { 0 },
            appUpdater = dueUpdater,
            currentVersionName = "0.1.1",
            currentVersionCode = 2L,
            clockEpochMs = { now }
        )
        awaitCondition { dueVm.uiState.value.updateState.availableRelease != null }
        assertEquals(now, prefsRepo.lastCheckSaved)
        assertEquals(0, dueUpdater.downloadCalls)
        assertFalse(dueVm.uiState.value.updateState.showUpdateDialog)
    }

    @Test
    fun viewModel_manualCheckDownloadPermissionAndVerificationAbortFlow() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val release = sampleRelease("v0.1.2")
        val prefsRepo = FakePrefsRepo(UserPreferences(hasCleanedLegacyDemo = true, autoCheckUpdates = false))
        val updater = FakeAppUpdater(
            checkResult = UpdateCheckResult.UpdateAvailable(release),
            canInstall = false
        )

        val vm = AetherFilesViewModel(
            application = app,
            fileRepository = FileRepository(app, TrashRepository(tempFolder.newFolder("m1_trash"))),
            preferencesRepository = prefsRepo,
            hasMediaPermissionProvider = { false },
            hasAllFilesAccessProvider = { false },
            legacyDemoCleaner = { 0 },
            appUpdater = updater,
            currentVersionName = "0.1.1",
            currentVersionCode = 2L
        )
        awaitCondition { vm.uiState.value.isBootstrapped }

        // Manual check opens update dialog
        vm.checkForUpdatesManually()
        awaitCondition { vm.uiState.value.updateState.showUpdateDialog }
        assertEquals("v0.1.2", vm.uiState.value.updateState.availableRelease?.tagName)

        // Start download -> verified -> permission missing -> guides user without launching installer
        vm.startUpdateDownloadAndInstall()
        awaitCondition { vm.uiState.value.updateState.needsInstallPermission }
        assertEquals(1, updater.downloadCalls)
        assertEquals(0, updater.launchCalls)

        // Returning without granting permission -> no error, no re-open settings
        vm.openInstallPermissionSettings()
        assertEquals(1, updater.openSettingsCalls)
        vm.onAppResumed()
        awaitCondition { !vm.uiState.value.updateState.awaitingInstallPermission }
        assertEquals(1, updater.openSettingsCalls)
        assertEquals(0, updater.launchCalls)
        assertNull(vm.uiState.value.updateState.installErrorMessage)

        // Granting permission + resuming -> launches installer ONCE and closes dialog (cancel = zero error)
        updater.canInstall = true
        vm.openInstallPermissionSettings()
        vm.onAppResumed()
        awaitCondition { updater.launchCalls == 1 && !vm.uiState.value.updateState.showUpdateDialog }
        assertEquals(1, updater.launchCalls)
        assertFalse(vm.uiState.value.updateState.showUpdateDialog)
        assertNull(vm.uiState.value.updateState.installErrorMessage)

        // Verification failure aborts install with clear error
        updater.downloadResult = UpdateDownloadProgress.Failed("APK SHA-256 校驗不符，已中止安裝並刪除檔案")
        vm.openUpdateDialog()
        vm.startUpdateDownloadAndInstall()
        awaitCondition { vm.uiState.value.updateState.installErrorMessage != null }
        assertEquals(1, updater.launchCalls)
        assertTrue(vm.uiState.value.updateState.installErrorMessage!!.contains("SHA-256"))

        // Manual check when offline shows friendly error
        updater.checkResult = UpdateCheckResult.Failed("目前無法連線至 GitHub，請確認網路連線後再試")
        vm.checkForUpdatesManually()
        awaitCondition { vm.uiState.value.updateState.statusFeedback is UpdateStatusFeedback.Error }
        assertTrue(
            (vm.uiState.value.updateState.statusFeedback as UpdateStatusFeedback.Error).message.contains("GitHub")
        )
    }
}
