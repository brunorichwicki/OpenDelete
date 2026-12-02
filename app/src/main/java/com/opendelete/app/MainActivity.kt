package com.opendelete.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.opendelete.app.ui.AppRoot
import com.opendelete.app.ui.theme.OpenDeleteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Fundo sempre preto: ícones claros nas barras, mesmo com o sistema em modo claro.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val container = (application as OpenDeleteApp).container
        setContent {
            OpenDeleteTheme {
                AppRoot(container)
            }
        }
    }
}
