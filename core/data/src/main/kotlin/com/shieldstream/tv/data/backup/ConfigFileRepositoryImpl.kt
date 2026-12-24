package com.shieldstream.tv.data.backup

import android.content.Context
import android.content.SharedPreferences
import com.shieldstream.tv.data.repository.EpisodeTrackingRepositoryImpl
import com.shieldstream.tv.data.repository.MyListRepositoryImpl
import com.shieldstream.tv.data.repository.WatchProgressRepositoryImpl
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.ApiService
import com.shieldstream.tv.domain.BackupError
import com.shieldstream.tv.domain.BackupException
import com.shieldstream.tv.domain.ConfigFileRepository
import com.shieldstream.tv.domain.DebridService
import com.shieldstream.tv.domain.MyListEntry
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.model.AppLanguage
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.model.KidsAge
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.Profile
import com.shieldstream.tv.model.ProfileTheme
import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitleColor
import com.shieldstream.tv.model.SubtitleEdge
import com.shieldstream.tv.model.SubtitleFont
import com.shieldstream.tv.model.SubtitlePreference
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Recoge la configuración de la tele en el formato común y aplica la de un archivo. */
@Singleton
class ConfigFileRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileRepository,
    private val tokens: TokenStore,
) : ConfigFileRepository {

    private val settingsPrefs get() = prefs(AppLanguage.PREFS)

    override fun export(password: String): String = BackupCodec.encode(collect(withKeys = password.isNotEmpty()), password)

    private fun collect(withKeys: Boolean): BackupData {
        val prefs = settingsPrefs
        val all = prefs.all
        val debrid = runCatching { DebridService.valueOf(prefs.getString("debrid_service", null) ?: "") }
            .getOrDefault(DebridService.REAL_DEBRID)
        fun secret(service: ApiService) = if (withKeys) tokens.getSecret(TokenStore.keyNameFor(service)).orEmpty() else ""
        fun set(key: String) = prefs.getStringSet(key, null).orEmpty().toSet()
        // Lo que en Windows es de toda la app y en la tele de cada perfil: se toma del perfil adulto en uso.
        val main = profiles.active.value.takeUnless { it.kids }
            ?: profiles.profiles.value.firstOrNull { !it.kids } ?: profiles.active.value

        return BackupData(
            hasKeys = withKeys,
            source = "tv",
            settings = BackupSettings(
                tmdbKey = secret(ApiService.TMDB),
                debrid = debrid.name,
                debridKey = secret(debrid.apiService),
                addons = secret(ApiService.AIOSTREAMS),
                spanishFirst = main.spanishFirst,
                spanishOnly = main.spanishOnlySources,
                showCast = prefs.getBoolean("show_cast", true),
                keepChosenSource = !prefs.getBoolean("switch_from_picked_source", true),
                subtitleStyle = main.subtitleAppearance.toBackup(),
                autoNext = prefs.getBoolean("auto_next_episode", true),
                language = Lang.current.name,
                excludedQualities = set("source_excluded_qualities"),
                excludedHdr = set("source_excluded_hdr_types"),
                excludedAudio = set("source_excluded_audio_codecs"),
            ),
            tv = TvSettings(
                strings = STRING_PREFS.mapNotNull { k -> (all[k] as? String)?.let { k to it } }.toMap(),
                booleans = BOOLEAN_PREFS.mapNotNull { k -> (all[k] as? Boolean)?.let { k to it } }.toMap(),
                ints = INT_PREFS.mapNotNull { k -> (all[k] as? Int)?.let { k to it } }.toMap(),
                sets = SET_PREFS.filter { it in all }.associateWith { set(it) },
                secrets = if (!withKeys) emptyMap() else ApiService.entries.mapNotNull { service ->
                    val name = TokenStore.keyNameFor(service)
                    tokens.getSecret(name)?.takeIf { it.isNotBlank() }?.let { name to it }
                }.toMap(),
            ),
            profiles = profiles.profiles.value.map { collectProfile(it, withPin = withKeys) },
        )
    }

    private fun collectProfile(p: Profile, withPin: Boolean): BackupProfile {
        val myList = prefs(MyListRepositoryImpl.prefsNameFor(p.id)).all.mapNotNull { (key, value) ->
            val type = MediaType.entries.firstOrNull { it.name == key.substringBefore('_') } ?: return@mapNotNull null
            val id = key.substringAfter('_').takeIf { it.isNotBlank() } ?: return@mapNotNull null
            BackupItem(id, type.name, addedAt = value as? Long ?: 0L)
        }
        val progress = prefs(WatchProgressRepositoryImpl.prefsNameFor(p.id)).all.mapNotNull { (key, value) ->
            val saved = (value as? String)?.let(WatchProgressRepositoryImpl::decode) ?: return@mapNotNull null
            ProgressMapping.toBackup(key, saved)
        }
        val tracking = prefs(EpisodeTrackingRepositoryImpl.prefsNameFor(p.id))
        fun tracked(key: String) = tracking.getStringSet(key, null).orEmpty().toSet()
        val look = p.subtitleAppearance
        return BackupProfile(
            profile = BackupProfileInfo(
                id = p.id,
                name = p.name,
                avatar = p.avatar,
                // Una foto subida a esta tele es un archivo suyo: en otro aparato no existe.
                image = p.avatarImage?.takeIf(::isPortableImage),
                // En copias sin contraseña el archivo va en claro y un PIN de 4 dígitos se fuerza al instante.
                pinHash = if (withPin) p.pinHash else null,
                kids = p.kids,
                theme = p.theme.name,
                hiddenCategories = p.hiddenCategories,
            ),
            library = BackupLibrary(myList, progress),
            tv = TvProfile(
                spanishFirst = p.spanishFirst,
                spanishOnly = p.spanishOnlySources,
                subtitlePreference = p.subtitlePreference.name,
                sizePercent = look.sizePercent,
                verticalPositionPercent = look.verticalPositionPercent,
                textColor = look.textColor.name,
                backgroundColor = look.backgroundColor.name,
                outlineColor = look.outlineColor.name,
                applyEmbeddedStyles = look.applyEmbeddedStyles,
                font = look.font.name,
                edge = look.edge.name,
                experimentalSubtitleSync = p.experimentalSubtitleSync,
                matchContentFrameRate = p.matchContentFrameRate,
                followed = tracked("followed"),
                dismissed = tracked("dismissed"),
                hiddenShows = tracked("hidden_shows"),
                notifications = tracking.getBoolean("notifications", false),
                tracks = prefs("track_memory_${p.id}").all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap(),
                kidsMaxAge = p.kidsMaxAge,
                homeRowOrder = p.homeRowOrder,
                hiddenHomeRows = p.hiddenHomeRows,
                subtitleHdrBrightness = look.hdrBrightnessPercent,
            ),
        )
    }

    override fun import(text: String, password: String): Boolean {
        val data = BackupCodec.decode(text, password)
        val disposable = unusedDefaultProfile(data)
        val current = profiles.profiles.value.map { it.id }.toSet() - setOfNotNull(disposable)
        if ((current + data.profiles.map { it.profile.id }).size > Profile.MAX) {
            throw BackupException(BackupError.TOO_MANY_PROFILES)
        }
        applySettings(data)
        data.profiles.forEachIndexed { index, entry ->
            applyProfile(entry, data.settings)
            // Tras el primero (no se puede borrar el único) y antes del resto (para que quepan los cinco).
            if (index == 0 && disposable != null) profiles.delete(disposable)
        }
        if (disposable != null) {
            profiles.profiles.value.firstOrNull { !it.kids }?.let { profiles.select(it.id) }
            prefs("profiles").edit().commit()
        }
        return data.hasKeys
    }

    /** El perfil «Principal» que crea una instalación nueva, si sigue sin usar y la copia no lo trae. */
    private fun unusedDefaultProfile(data: BackupData): String? {
        val only = profiles.profiles.value.singleOrNull() ?: return null
        if (only.id != Profile.DEFAULT_ID || only.name !in DEFAULT_NAMES) return null
        if (data.profiles.isEmpty() || data.profiles.any { it.profile.id == only.id }) return null
        if (only.kids || only.pinHash != null || only.traktUser != null || only.avatarImage != null) return null
        val tracking = prefs(EpisodeTrackingRepositoryImpl.prefsNameFor(only.id))
        val used = prefs(MyListRepositoryImpl.prefsNameFor(only.id)).all.isNotEmpty() ||
            prefs(WatchProgressRepositoryImpl.prefsNameFor(only.id)).all.isNotEmpty() ||
            !tracking.getStringSet("followed", null).isNullOrEmpty()
        return only.id.takeUnless { used }
    }

    // Todo con commit(): la app se reinicia a continuación y un apply() pendiente se perdería.
    private fun applySettings(data: BackupData) {
        val s = data.settings
        val tv = data.tv
        val editor = settingsPrefs.edit()
        if (s.language.isNotBlank() && AppLanguage.fromName(s.language) != null) editor.putString(AppLanguage.PREF_KEY, s.language)
        editor.putBoolean("show_cast", s.showCast)
            .putBoolean("auto_next_episode", s.autoNext)
            .putBoolean("switch_from_picked_source", !s.keepChosenSource)
            .putStringSet("source_excluded_qualities", s.excludedQualities)
            .putStringSet("source_excluded_hdr_types", s.excludedHdr)
            .putStringSet("source_excluded_audio_codecs", s.excludedAudio)
        // debrid_service solo se aplica si la copia trae clave de ese servicio (más abajo), para no dejar activo un debrid sin clave.
        tv?.strings?.filterKeys { it in STRING_PREFS && it != "debrid_service" }?.forEach { (k, v) -> editor.putString(k, v) }
        tv?.booleans?.filterKeys { it in BOOLEAN_PREFS }?.forEach { (k, v) -> editor.putBoolean(k, v) }
        tv?.ints?.filterKeys { it in INT_PREFS }?.forEach { (k, v) -> editor.putInt(k, v) }
        tv?.sets?.filterKeys { it in SET_PREFS }?.forEach { (k, v) -> editor.putStringSet(k, v) }

        // Una clave que no viene en la copia deja la que hubiera.
        val secrets = mutableMapOf<String, String>()
        val names = ApiService.entries.map { TokenStore.keyNameFor(it) }.toSet()
        tv?.secrets?.forEach { (name, value) -> if (name in names && value.isNotBlank()) secrets[name] = value }
        if (s.tmdbKey.isNotBlank()) secrets[TokenStore.TMDB_KEY] = s.tmdbKey
        if (s.addons.isNotBlank()) secrets[TokenStore.keyNameFor(ApiService.AIOSTREAMS)] = s.addons
        val debrid = DebridService.entries.firstOrNull { it.name == s.debrid }
        if (debrid != null && s.debridKey.isNotBlank()) {
            secrets[TokenStore.keyNameFor(debrid.apiService)] = s.debridKey
            editor.putString("debrid_service", debrid.name)
        }
        editor.commit()
        if (secrets.isNotEmpty()) tokens.setSecretsNow(secrets)
    }

    private fun applyProfile(entry: BackupProfile, settings: BackupSettings) {
        val info = entry.profile
        val tv = entry.tv
        val local = profiles.profiles.value.firstOrNull { it.id == info.id }
        val base = local ?: Profile(info.id, info.name, info.avatar, kids = info.kids)
        val merged = base.copy(
            name = info.name,
            avatar = info.avatar,
            avatarImage = info.image?.takeIf(::isPortableImage) ?: local?.avatarImage?.takeUnless(::isPortableImage),
            // Si la copia no trae PIN (p. ej. exportación sin contraseña), conservar el PIN que ya tenía este perfil.
            pinHash = info.pinHash ?: local?.pinHash,
            kids = info.kids,
            theme = ProfileTheme.entries.firstOrNull { it.name == info.theme } ?: ProfileTheme.BAMBI,
            hiddenCategories = info.hiddenCategories,
            spanishFirst = tv?.spanishFirst ?: (settings.spanishFirst || info.kids),
            spanishOnlySources = tv?.spanishOnly ?: (settings.spanishOnly || info.kids),
            subtitlePreference = tv?.let { t -> SubtitlePreference.entries.firstOrNull { it.name == t.subtitlePreference } }
                ?: base.subtitlePreference,
            subtitleAppearance = (tv?.appearance() ?: settings.subtitleStyle.toAppearance())
                .copy(hdrBrightnessPercent = tv?.subtitleHdrBrightness ?: base.subtitleAppearance.hdrBrightnessPercent)
                .normalized(),
            kidsMaxAge = tv?.kidsMaxAge?.takeIf { it in KidsAge.OPTIONS } ?: base.kidsMaxAge,
            homeRowOrder = tv?.homeRowOrder ?: base.homeRowOrder,
            hiddenHomeRows = tv?.hiddenHomeRows ?: base.hiddenHomeRows,
            experimentalSubtitleSync = tv?.experimentalSubtitleSync ?: base.experimentalSubtitleSync,
            matchContentFrameRate = tv?.matchContentFrameRate ?: base.matchContentFrameRate,
        )
        profiles.save(merged)
        // ProfileRepository.save() persiste con apply(); un commit() vacío fuerza el volcado a disco antes de reiniciar.
        prefs("profiles").edit().commit()

        val myList = prefs(MyListRepositoryImpl.prefsNameFor(info.id))
        val listEditor = myList.edit()
        entry.library.myList.forEach { item ->
            val type = MediaType.entries.firstOrNull { it.name == item.type } ?: return@forEach
            val key = MyListEntry.keyOf(type, item.id)
            if (!myList.contains(key)) listEditor.putLong(key, item.addedAt)
        }
        listEditor.commit()

        val progress = prefs(WatchProgressRepositoryImpl.prefsNameFor(info.id))
        val progressEditor = progress.edit()
        entry.library.progress.forEach { saved ->
            val (key, value) = ProgressMapping.fromBackup(saved) ?: return@forEach
            val mine = progress.getString(key, null)?.let(WatchProgressRepositoryImpl::decode)
            // Gana lo más reciente.
            if (mine == null || mine.updatedAt < value.updatedAt) progressEditor.putString(key, WatchProgressRepositoryImpl.encode(value))
        }
        progressEditor.commit()

        if (tv == null) return
        val tracking = prefs(EpisodeTrackingRepositoryImpl.prefsNameFor(info.id))
        fun union(key: String, more: Set<String>) = tracking.getStringSet(key, null).orEmpty() + more
        tracking.edit()
            .putStringSet("followed", union("followed", tv.followed))
            .putStringSet("dismissed", union("dismissed", tv.dismissed))
            .putStringSet("hidden_shows", union("hidden_shows", tv.hiddenShows))
            .putBoolean("notifications", tv.notifications)
            .commit()
        val tracks = prefs("track_memory_${info.id}").edit()
        tv.tracks.forEach { (k, v) -> tracks.putString(k, v) }
        tracks.commit()
    }

    private fun prefs(name: String): SharedPreferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun isPortableImage(url: String) =
        url.startsWith("https://") || url.startsWith("http://") || url.startsWith("file:///android_asset/")

    private fun TvProfile.appearance() = SubtitleAppearance(
        sizePercent = sizePercent,
        verticalPositionPercent = verticalPositionPercent,
        textColor = color(textColor, SubtitleColor.WHITE),
        backgroundColor = color(backgroundColor, SubtitleColor.TRANSPARENT),
        outlineColor = color(outlineColor, SubtitleColor.BLACK),
        applyEmbeddedStyles = applyEmbeddedStyles,
        font = SubtitleFont.entries.firstOrNull { it.name == font } ?: SubtitleFont.DEFAULT,
        edge = SubtitleEdge.entries.firstOrNull { it.name == edge } ?: SubtitleEdge.OUTLINE,
    )

    private fun color(name: String, fallback: SubtitleColor) = SubtitleColor.entries.firstOrNull { it.name == name } ?: fallback

    private companion object {
        val DEFAULT_NAMES = setOf("Principal", "Main")

        // Ajustes que sí viajan entre teles. Los del aparato (rendimiento, búfer, fondos en alta) se quedan en cada una.
        val STRING_PREFS = setOf("catalog_provider", "preferred_quality", "video_fit", "debrid_service", "backup_debrid", "app_skin")
        val BOOLEAN_PREFS = setOf(
            "intro_always", "search_qwerty", "auto_next_episode", "switch_from_picked_source",
            "auto_skip_intro", "show_cast", "tracks_panel_card", "hide_spoilers", "ask_rating",
        )
        val INT_PREFS = setOf("home_row_item_limit", "resume_rewind_seconds", "screensaver_minutes")
        val SET_PREFS = setOf(
            "source_providers_off", "source_excluded_qualities", "source_excluded_hdr_types", "source_excluded_audio_codecs",
        )
    }
}
