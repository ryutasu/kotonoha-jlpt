package io.github.ryutasu.kotonoha

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import io.github.ryutasu.kotonoha.ui.KotonohaNavHost
import io.github.ryutasu.kotonoha.ui.theme.KotonohaTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { KotonohaTheme { KotonohaNavHost() } }
    }
}
