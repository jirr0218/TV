package com.shieldstream.tv.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.Window
import android.view.WindowInsetsController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Pantalla inmersiva mientras se reproduce: oculta la barra de estado y la de navegación. En Android TV no hay barras,
 * pero los TV box con Android normal (sin Leanback) las dibujan encima del vídeo. Se vuelven a ocultar al volver a la
 * app (otra ventana o un diálogo del sistema las pueden haber traído) y se restauran al salir del reproductor.
 */
@Composable
fun ImmersiveWhilePlaying() {
    val activity = LocalContext.current.findHostActivity() ?: return
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(activity, lifecycleOwner) {
        val window = activity.window
        fun hide() = setImmersive(window, true)
        fun show() = setImmersive(window, false)
        // Antes de API 30 el sistema borra las banderas cuando las barras reaparecen: se reponen al cambiar.
        @Suppress("DEPRECATION")
        val visibility = View.OnSystemUiVisibilityChangeListener { hide() }
        if (Build.VERSION.SDK_INT < 30) {
            @Suppress("DEPRECATION")
            window.decorView.setOnSystemUiVisibilityChangeListener(visibility)
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) hide() }
        lifecycleOwner.lifecycle.addObserver(observer)
        hide()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (Build.VERSION.SDK_INT < 30) {
                @Suppress("DEPRECATION")
                window.decorView.setOnSystemUiVisibilityChangeListener(null)
            }
            show()
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/** Oculta (o devuelve) la barra de estado y la de navegación de [window]. */
fun setImmersive(window: Window, immersive: Boolean) {
    if (Build.VERSION.SDK_INT >= 30) {
        val controller = window.insetsController ?: return
        if (immersive) {
            controller.hide(WindowInsets.Type.systemBars())
            // Si algo las trae (un gesto, un diálogo), se van solas en vez de quedarse.
            controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsets.Type.systemBars())
        }
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (immersive) {
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } else {
            View.SYSTEM_UI_FLAG_VISIBLE
        }
    }
}
