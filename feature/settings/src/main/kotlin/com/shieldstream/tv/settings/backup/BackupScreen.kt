package com.shieldstream.tv.settings.backup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldstream.tv.ui.component.QrCode
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.component.TvButton
import com.shieldstream.tv.ui.component.onBackKey
import com.shieldstream.tv.ui.component.restartApp
import com.shieldstream.tv.ui.theme.DisplayFont
import kotlinx.coroutines.delay

@Composable
fun BackupScreen(onDone: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val imported by viewModel.imported.collectAsStateWithLifecycle()
    val partialImport by viewModel.partialImport.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val button = remember { FocusRequester() }
    DisposableEffect(Unit) {
        viewModel.start()
        onDispose { viewModel.stop() }
    }
    LaunchedEffect(state::class) {
        withFrameNanos { }
        runCatching { button.requestFocus() }
    }
    // Tras importar (incluso si quedó a medias), reiniciar para que toda la app lea lo nuevo y salte el setup si ya tiene claves.
    LaunchedEffect(imported) {
        if (imported) {
            delay(if (partialImport) 2_200 else 1_200)
            restartApp(context)
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0E0F17)).onBackKey(enabled = !imported) { onDone() }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(localizedStringResource(StringsR.string.settings_backup_title), fontFamily = DisplayFont, fontSize = 40.sp, color = Color.White)
                Text(
                    localizedStringResource(
                        when {
                            partialImport -> StringsR.string.settings_backup_imported_partial
                            imported -> StringsR.string.settings_backup_imported
                            state is BackupUiState.Expired -> StringsR.string.settings_phone_config_expired
                            state is BackupUiState.Error -> StringsR.string.settings_phone_config_start_failed
                            else -> StringsR.string.settings_backup_body
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = when {
                        partialImport -> Color(0xFFFFB74D)
                        imported -> Color(0xFF46D369)
                        else -> Color.White.copy(alpha = 0.75f)
                    },
                )
                (state as? BackupUiState.Ready)?.let { Text(it.connection.displayUrl, color = Color.White, fontSize = 24.sp) }
                if (!imported) {
                    Row {
                        TvButton(
                            localizedStringResource(if (state is BackupUiState.Ready) StringsR.string.settings_done else StringsR.string.settings_retry),
                            onClick = { if (state is BackupUiState.Ready) onDone() else viewModel.start() },
                            modifier = Modifier.focusRequester(button),
                        )
                    }
                }
            }
            (state as? BackupUiState.Ready)?.let { ready ->
                Box(
                    Modifier.padding(start = 40.dp).size(280.dp)
                        .background(Color.White, RoundedCornerShape(14.dp)).padding(16.dp),
                ) {
                    QrCode(ready.connection.url, Modifier.fillMaxSize())
                }
            }
        }
    }
}
