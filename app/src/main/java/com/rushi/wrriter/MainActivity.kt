package com.rushi.wrriter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.rushi.wrriter.data.SafVaultRepository
import com.rushi.wrriter.quicknote.QuickNoteService
import com.rushi.wrriter.ui.navigation.WrriterNavHost
import com.rushi.wrriter.ui.theme.WrriterTheme

class MainActivity : ComponentActivity() {
    private val repository by lazy { SafVaultRepository(applicationContext) }

    // Brings the floating button back after a restart or an update.
    override fun onResume() {
        super.onResume()
        QuickNoteService.startIfEnabled(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WrriterTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = WrriterTheme.colors.ed) {
                    WrriterNavHost(repository = repository)
                }
            }
        }
    }
}
