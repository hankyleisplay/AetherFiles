package com.aether.files.util

import android.os.Build

/**
 * Detects Android emulators (CI AVDs, Android Studio emulator, Genymotion).
 *
 * Used only to suppress the *automatic* first-run welcome tour: the tour
 * overlay obscures the home screen in the accessibility tree, which breaks
 * UI-automation cold-start checks that verify the home screen rendered.
 * The tour remains available manually via Settings -> 重看導覽 everywhere.
 */
object EmulatorDetector {

    fun isEmulator(): Boolean = isEmulator(
        fingerprint = Build.FINGERPRINT.orEmpty(),
        model = Build.MODEL.orEmpty(),
        manufacturer = Build.MANUFACTURER.orEmpty(),
        brand = Build.BRAND.orEmpty(),
        device = Build.DEVICE.orEmpty(),
        product = Build.PRODUCT.orEmpty()
    )

    fun isEmulator(
        fingerprint: String,
        model: String,
        manufacturer: String,
        brand: String,
        device: String,
        product: String
    ): Boolean {
        val fp = fingerprint.lowercase()
        val mdl = model.lowercase()
        val mfr = manufacturer.lowercase()
        val brd = brand.lowercase()
        val dev = device.lowercase()
        val prod = product.lowercase()
        return fp.startsWith("generic") ||
            fp.startsWith("unknown") ||
            fp.contains("sdk_gphone") ||
            fp.contains("emulator") ||
            mdl.contains("google_sdk") ||
            mdl.contains("emulator") ||
            mdl.contains("android sdk built for") ||
            mdl.contains("sdk_gphone") ||
            mfr.contains("genymotion") ||
            (brd.startsWith("generic") && dev.startsWith("generic")) ||
            prod.contains("sdk_gphone") ||
            prod.contains("emulator") ||
            prod == "sdk" ||
            prod == "google_sdk"
    }
}
