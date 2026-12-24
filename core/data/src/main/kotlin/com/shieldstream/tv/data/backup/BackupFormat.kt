package com.shieldstream.tv.data.backup

import android.util.Base64
import com.shieldstream.tv.domain.BackupError
import com.shieldstream.tv.domain.BackupException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * El archivo «.bambi». Los nombres de los campos son los de Bambi para Windows (ConfigBackup.kt): no cambiarlos en un
 * sitio sin el otro. Lo que solo entiende la tele va en los bloques «tv», que Windows ignora.
 */

@Serializable
data class BackupData(
    val hasKeys: Boolean = false,
    val settings: BackupSettings = BackupSettings(),
    val profiles: List<BackupProfile> = emptyList(),
    /** «tv» o «windows». */
    val source: String = "windows",
    val tv: TvSettings? = null,
)

@Serializable
data class BackupSettings(
    val tmdbKey: String = "",
    val debrid: String = "REAL_DEBRID",
    val debridKey: String = "",
    val spanishFirst: Boolean = true,
    val spanishOnly: Boolean = false,
    val addons: String = "",
    val showCast: Boolean = true,
    val keepChosenSource: Boolean = false,
    val subtitleStyle: BackupSubtitleStyle = BackupSubtitleStyle(),
    val autoNext: Boolean = true,
    val language: String = "",
    val excludedQualities: Set<String> = emptySet(),
    val excludedHdr: Set<String> = emptySet(),
    val excludedAudio: Set<String> = emptySet(),
)

/** Cada opción es su número en el editor de subtítulos de Windows. */
@Serializable
data class BackupSubtitleStyle(
    val size: Int = 100,
    val position: Int = 6,
    val font: Int = 0,
    val color: Int = 0,
    val background: Int = 0,
    val edge: Int = 0,
    val original: Boolean = true,
)

@Serializable
data class BackupProfile(
    val profile: BackupProfileInfo,
    val library: BackupLibrary = BackupLibrary(),
    val tv: TvProfile? = null,
)

@Serializable
data class BackupProfileInfo(
    val id: String,
    val name: String,
    val avatar: Int = 0,
    val image: String? = null,
    val pinHash: String? = null,
    val kids: Boolean = false,
    val theme: String = "BAMBI",
    /** Nunca null: Windows no lo admite. */
    val hiddenCategories: Set<String> = com.shieldstream.tv.model.Category.DEFAULT_HIDDEN,
)

@Serializable
data class BackupLibrary(
    val myList: List<BackupItem> = emptyList(),
    val progress: List<BackupProgress> = emptyList(),
)

/** La tele solo guarda tipo e id; Windows completa el título y el póster al importar. */
@Serializable
data class BackupItem(
    val id: String,
    val type: String,
    val title: String = "",
    val addedAt: Long = 0,
)

@Serializable
data class BackupProgress(
    val item: BackupItem,
    val season: Int? = null,
    val episode: Int? = null,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val updatedAt: Long = 0,
    val finished: Boolean = false,
)

/** Ajustes de la tele que no existen en Windows. Las claves de [secrets] solo van en copias cifradas. */
@Serializable
data class TvSettings(
    val strings: Map<String, String> = emptyMap(),
    val booleans: Map<String, Boolean> = emptyMap(),
    val ints: Map<String, Int> = emptyMap(),
    val sets: Map<String, Set<String>> = emptyMap(),
    val secrets: Map<String, String> = emptyMap(),
)

@Serializable
data class TvProfile(
    val spanishFirst: Boolean = false,
    val spanishOnly: Boolean = false,
    val subtitlePreference: String = "OFF",
    val sizePercent: Int = 100,
    val verticalPositionPercent: Int = 5,
    val textColor: String = "WHITE",
    val backgroundColor: String = "TRANSPARENT",
    val outlineColor: String = "BLACK",
    val applyEmbeddedStyles: Boolean = true,
    val font: String = "DEFAULT",
    val edge: String = "OUTLINE",
    val experimentalSubtitleSync: Boolean = true,
    val matchContentFrameRate: Boolean = true,
    val followed: Set<String> = emptySet(),
    val dismissed: Set<String> = emptySet(),
    val hiddenShows: Set<String> = emptySet(),
    val notifications: Boolean = false,
    /** Audio y subtítulos recordados de cada serie. */
    val tracks: Map<String, String> = emptyMap(),
    /** Los siguientes son null en copias hechas antes de que existieran. */
    val kidsMaxAge: Int? = null,
    val homeRowOrder: List<String>? = null,
    val hiddenHomeRows: Set<String>? = null,
    val subtitleHdrBrightness: Int? = null,
)

/** Leer y escribir el archivo: con contraseña, PBKDF2-HMAC-SHA256 + AES-GCM. */
object BackupCodec {
    const val FORMAT = "bambi-config"
    const val VERSION = 1
    const val MIN_PASSWORD = 6
    private const val ITERATIONS = 210_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val MAX_CHARS = 5 * 1024 * 1024

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val plainJson = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true; explicitNulls = false }
    private val safeId = Regex("[A-Za-z0-9_-]{1,64}")

    @Serializable
    private data class Envelope(
        val format: String,
        val version: Int,
        val data: BackupData? = null,
        val iterations: Int? = null,
        val salt: String? = null,
        val iv: String? = null,
        val payload: String? = null,
    )

    /** [data] tiene que venir ya sin claves ni PIN si [password] está vacía. */
    fun encode(data: BackupData, password: String): String {
        return if (password.isEmpty()) {
            plainJson.encodeToString(Envelope.serializer(), Envelope(FORMAT, VERSION, data = data))
        } else {
            if (password.length < MIN_PASSWORD) fail(BackupError.SHORT_PASSWORD)
            val salt = random(16)
            val iv = random(12)
            val bytes = cipher(Cipher.ENCRYPT_MODE, password, salt, iv, ITERATIONS)
                .doFinal(json.encodeToString(BackupData.serializer(), data).toByteArray(Charsets.UTF_8))
            val envelope = Envelope(FORMAT, VERSION, iterations = ITERATIONS, salt = base64(salt), iv = base64(iv), payload = base64(bytes))
            json.encodeToString(Envelope.serializer(), envelope)
        }
    }

    fun decode(text: String, password: String): BackupData {
        if (text.length > MAX_CHARS) fail(BackupError.NOT_A_BACKUP)
        val envelope = runCatching { json.decodeFromString(Envelope.serializer(), text.trimStart('\uFEFF', '\u200B', '\u0000', ' ', '\t', '\r', '\n')) }.getOrNull()
        if (envelope == null || envelope.format != FORMAT) fail(BackupError.NOT_A_BACKUP)
        if (envelope.version > VERSION) fail(BackupError.NEWER_VERSION)
        val data = envelope.data ?: decrypt(envelope, password)
        val ids = data.profiles.map { it.profile.id }
        if (!ids.all(safeId::matches) || ids.toSet().size != ids.size) fail(BackupError.DAMAGED)
        return data
    }

    private fun decrypt(envelope: Envelope, password: String): BackupData {
        if (password.isEmpty()) fail(BackupError.NEEDS_PASSWORD)
        val iterations = envelope.iterations ?: 0
        if (iterations !in 1..MAX_ITERATIONS) fail(BackupError.DAMAGED)
        return try {
            val salt = Base64.decode(envelope.salt!!, Base64.DEFAULT)
            val iv = Base64.decode(envelope.iv!!, Base64.DEFAULT)
            val payload = Base64.decode(envelope.payload!!, Base64.DEFAULT)
            val plain = cipher(Cipher.DECRYPT_MODE, password, salt, iv, iterations)
                .doFinal(payload)
            json.decodeFromString(BackupData.serializer(), String(plain, Charsets.UTF_8))
        } catch (e: AEADBadTagException) {
            fail(BackupError.WRONG_PASSWORD)
        } catch (e: Exception) {
            fail(BackupError.DAMAGED)
        }
    }

    private fun fail(error: BackupError): Nothing = throw BackupException(error)

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray, iterations: Int): Cipher {
        val key = pbkdf2HmacSha256(password.toByteArray(Charsets.UTF_8), salt, iterations, 32)
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
    }

    /** PBKDF2-HMAC-SHA256 manual (RFC 8018): SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256") requiere API 26+, y minSdk es 21. */
    private fun pbkdf2HmacSha256(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val hLen = mac.macLength
        val blocks = (dkLen + hLen - 1) / hLen
        val out = ByteArray(blocks * hLen)
        val blockIndex = ByteBuffer.allocate(4)
        for (i in 1..blocks) {
            mac.reset()
            mac.update(salt)
            blockIndex.clear()
            blockIndex.putInt(i)
            mac.update(blockIndex.array())
            var u = mac.doFinal()
            System.arraycopy(u, 0, out, (i - 1) * hLen, hLen)
            for (c in 2..iterations) {
                mac.reset()
                u = mac.doFinal(u)
                val offset = (i - 1) * hLen
                for (j in 0 until hLen) {
                    out[offset + j] = (out[offset + j].toInt() xor u[j].toInt()).toByte()
                }
            }
        }
        return out.copyOf(dkLen)
    }

    private fun random(size: Int) = ByteArray(size).also { SecureRandom().nextBytes(it) }

    private fun base64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
