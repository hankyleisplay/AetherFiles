package com.aether.files.vault

import com.aether.files.lan.LanFileServer
import com.aether.files.lan.LanServerConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

class VaultAndLanServerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun vaultCryptoRoundTripAndTamperRejection() {
        val keyProvider = InMemoryVaultKeyProvider()
        val key = keyProvider.getOrCreateSecretKey()
        val plain = ByteArray(150_000) { (it % 251).toByte() } // Multi-chunk

        val cipherOut = ByteArrayOutputStream()
        VaultCrypto.encryptStream(ByteArrayInputStream(plain), cipherOut, key)
        val cipherBytes = cipherOut.toByteArray()

        val plainOut = ByteArrayOutputStream()
        VaultCrypto.decryptStream(ByteArrayInputStream(cipherBytes), plainOut, key)
        assertArrayEquals(plain, plainOut.toByteArray())

        // Flip one byte in ciphertext and confirm GCM rejects tampering
        val tampered = cipherBytes.copyOf()
        tampered[tampered.size / 2] = (tampered[tampered.size / 2].toInt() xor 0xFF).toByte()
        try {
            VaultCrypto.decryptStream(ByteArrayInputStream(tampered), ByteArrayOutputStream(), key)
            fail("Expected AEADBadTagException on tampered vault stream")
        } catch (_: Exception) {
            // expected
        }
    }

    @Test
    fun vaultRepositoryPinImportExportAndTempPurge() {
        val repo = VaultRepository(
            vaultDir = tempFolder.newFolder("vault_store"),
            tempPreviewDir = tempFolder.newFolder("vault_tmp"),
            keyProvider = InMemoryVaultKeyProvider()
        )
        assertFalse(repo.isInitialized())
        repo.setupPin("2580", biometricEnabled = true).getOrThrow()
        assertTrue(repo.verifyPin("2580"))
        assertFalse(repo.verifyPin("0000"))

        val src = tempFolder.newFile("diary.txt").apply { writeText("top secret") }
        val entry = repo.importFile(src, deleteOriginal = true).getOrThrow()
        assertFalse(src.exists())

        val preview = repo.decryptForPreview(entry).getOrThrow()
        assertEquals("top secret", preview.readText())

        repo.purgeTempPreviewFiles()
        assertFalse(preview.exists())

        val exportDir = tempFolder.newFolder("exported")
        val exported = repo.exportEntry(entry, exportDir, removeFromVault = true).getOrThrow()
        assertEquals("top secret", exported.readText())
        assertTrue(repo.listEntries().isEmpty())
    }

    @Test
    fun lanFileServerGuardsTraversalEnforcesAuthAndReadOnly() {
        val root = tempFolder.newFolder("lan_root")
        File(root, "hello.txt").writeText("Aether LAN OK")

        assertNull(LanFileServer.resolveSafePath(root, "/../../etc/passwd"))
        assertNotNull(LanFileServer.resolveSafePath(root, "/hello.txt"))

        val config = LanServerConfig(
            port = 0,
            sharedRootPath = root.absolutePath,
            readOnly = true,
            username = "lee",
            password = "secret"
        )
        val server = LanFileServer(config)
        val port = server.start()
        try {
            // Unauthenticated -> 401
            val unauthConn = (URL("http://127.0.0.1:$port/hello.txt").openConnection() as HttpURLConnection)
            assertEquals(401, unauthConn.responseCode)

            val authHeader = "Basic " + Base64.getEncoder().encodeToString("lee:secret".toByteArray())

            // Authenticated GET -> 200
            val getConn = (URL("http://127.0.0.1:$port/hello.txt").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", authHeader)
            }
            assertEquals(200, getConn.responseCode)
            assertEquals("Aether LAN OK", getConn.inputStream.bufferedReader().readText())

            // Read-only PUT -> 403
            val putConn = (URL("http://127.0.0.1:$port/new.txt").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                setRequestProperty("Authorization", authHeader)
                outputStream.write("blocked".toByteArray())
            }
            assertEquals(403, putConn.responseCode)
        } finally {
            server.stop()
        }
    }
}
