package com.shieldstream.tv.data.backup

import android.content.Context
import android.content.SharedPreferences
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.BackupRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copia de la configuración de Bambi para llevarla a otro dispositivo: ajustes, perfiles, claves de servicios,
 * sesiones de Trakt, progreso, Mi lista y addons. Son las SharedPreferences de la app (menos las internas de Android
 * y las de caché) y los secretos de [TokenStore]. Viaja cifrada con el código que se ve en la pantalla de origen.
 */
@Singleton
class BambiBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tokens: TokenStore,
) : BackupRepository {
    override fun exportSealed(code: String): ByteArray = encrypt(export().toString().toByteArray(), code)

    override fun importSealed(data: ByteArray, code: String) = import(JSONObject(String(decrypt(data, code))))

    // La caché de imágenes la vacía su propio cargador (Coil la tiene abierta): aquí no se toca.
    private fun cacheDirs(): List<File> =
        context.cacheDir.listFiles().orEmpty().filter { it.name != "image_cache" } + File(context.filesDir, "home_cache")

    override fun cacheSize(): Long = cacheDirs().sumOf { f -> f.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }

    override fun clearCaches(): Long {
        val before = cacheSize()
        cacheDirs().forEach { it.deleteRecursively() }
        return (before - cacheSize()).coerceAtLeast(0)
    }

    fun export(): JSONObject {
        val prefs = JSONObject()
        for (name in prefNames()) {
            val values = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                encode(value)?.let { values.put(key, it) }
            }
            prefs.put(name, values)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("createdAt", System.currentTimeMillis())
            .put("prefs", prefs)
            .put("secrets", JSONObject(tokens.exportSecrets()))
    }

    /**
     * Sustituye la configuración por la de [backup]. Hay que reiniciar la app después.
     * Primero se lee y valida todo el archivo; solo si está entero se toca algo, para que un archivo dañado no deje
     * la configuración a medias.
     */
    fun import(backup: JSONObject) {
        require(backup.optInt("format") == FORMAT) { "Formato de copia desconocido" }
        val prefs = backup.getJSONObject("prefs")
        val plan = prefs.keys().asSequence()
            .filter(::isTransferable)
            .associateWith { name ->
                val values = prefs.getJSONObject(name)
                values.keys().asSequence().map { key -> decode(key, values.getJSONObject(key)) }.toList()
            }
        val secrets = backup.getJSONObject("secrets")
        val secretValues = secrets.keys().asSequence().associateWith { secrets.getString(it) }

        // Lo que no viene en la copia (de este aparato) se borra, para que quede igual que el de origen.
        for (name in prefNames()) {
            if (name !in plan) context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        plan.forEach { (name, writes) ->
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            writes.forEach { write -> write(editor) }
            editor.commit()
        }
        tokens.importSecrets(secretValues)
    }

    private fun prefNames(): List<String> {
        val dir = File(context.applicationInfo.dataDir, "shared_prefs")
        return dir.listFiles().orEmpty()
            .filter { it.name.endsWith(".xml") }
            .map { it.name.removeSuffix(".xml") }
            .filter(::isTransferable)
    }

    private fun encode(value: Any?): JSONObject? = when (value) {
        is String -> JSONObject().put("t", "s").put("v", value)
        is Boolean -> JSONObject().put("t", "b").put("v", value)
        is Int -> JSONObject().put("t", "i").put("v", value)
        is Long -> JSONObject().put("t", "l").put("v", value)
        is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
        is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.filterIsInstance<String>()))
        else -> null
    }

    /** Lo que hay que escribir en el editor, ya leído (si el valor está mal, falla al leerlo y no al escribir). */
    private fun write(block: SharedPreferences.Editor.() -> Unit): (SharedPreferences.Editor) -> Unit = { editor -> editor.block() }

    private fun decode(key: String, o: JSONObject): (SharedPreferences.Editor) -> Unit = when (o.optString("t")) {
        "s" -> o.getString("v").let { v -> write { putString(key, v) } }
        "b" -> o.getBoolean("v").let { v -> write { putBoolean(key, v) } }
        "i" -> o.getInt("v").let { v -> write { putInt(key, v) } }
        "l" -> o.getLong("v").let { v -> write { putLong(key, v) } }
        "f" -> o.getDouble("v").toFloat().let { v -> write { putFloat(key, v) } }
        "ss" -> o.getJSONArray("v").let { a -> (0 until a.length()).map(a::getString).toSet() }
            .let { v -> write { putStringSet(key, v) } }
        else -> write { }
    }

    companion object {
        const val FORMAT = 1

        /** Fuera: los secretos (van aparte), lo interno de Android/WebView y lo que es caché de este aparato. */
        fun isTransferable(name: String): Boolean =
            name != SECURE_PREFS &&
                !name.startsWith("androidx.") &&
                !name.startsWith("WebView") &&
                !name.startsWith("com.google.") &&
                name !in THIS_DEVICE

        /** De este aparato: cachés, ficheros descargados, canales de la tele y marcas de cierre del reproductor. */
        private val THIS_DEVICE = setOf("featured", "updates", "downloads", "android_tv_channels", "seek_thumbnails_guard", "this_device")

        private const val SECURE_PREFS = "secure_prefs"

        private const val ITERATIONS = 20_000

        /** Cifra [plain] con una clave derivada de [code] (PBKDF2 + AES-GCM): sal(16) · iv(12) · datos. */
        fun encrypt(plain: ByteArray, code: String): ByteArray {
            val random = SecureRandom()
            val salt = ByteArray(16).also(random::nextBytes)
            val iv = ByteArray(12).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(code, salt), GCMParameterSpec(128, iv))
            return salt + iv + cipher.doFinal(plain)
        }

        fun decrypt(data: ByteArray, code: String): ByteArray {
            require(data.size > 28) { "Copia vacía" }
            val salt = data.copyOfRange(0, 16)
            val iv = data.copyOfRange(16, 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(code, salt), GCMParameterSpec(128, iv))
            return cipher.doFinal(data, 28, data.size - 28)
        }

        private fun key(code: String, salt: ByteArray): SecretKeySpec {
            val spec = PBEKeySpec(code.toCharArray(), salt, ITERATIONS, 256)
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        }
    }
}
