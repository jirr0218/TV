package com.shieldstream.tv.domain

/** Por qué no se ha podido exportar o importar; [code] es lo que entiende la página del móvil. */
enum class BackupError(val code: String) {
    NOT_A_BACKUP("not_a_backup"),
    NEWER_VERSION("newer_version"),
    NEEDS_PASSWORD("needs_password"),
    WRONG_PASSWORD("wrong_password"),
    SHORT_PASSWORD("short_password"),
    DAMAGED("damaged"),
    TOO_MANY_PROFILES("too_many_profiles"),
}

class BackupException(val error: BackupError) : Exception(error.code)

/** La configuración en un archivo, el mismo formato que Bambi para Windows. */
interface ConfigFileRepository {
    /** Con [password] vacía, sin claves ni addons. */
    fun export(password: String): String

    /**
     * Aplica el archivo (no borra perfiles, listas ni progreso) y devuelve si traía claves. Los repositorios abiertos no
     * se enteran: hay que reiniciar la app después.
     */
    fun import(text: String, password: String): Boolean
}
