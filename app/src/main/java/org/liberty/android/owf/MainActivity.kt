package org.liberty.android.owf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.liberty.android.owf.ui.MainScreen
import org.liberty.android.owf.ui.theme.OmniWebFetcherTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OmniWebFetcherTheme {
                MainScreen()
            }
        }
    }
}
