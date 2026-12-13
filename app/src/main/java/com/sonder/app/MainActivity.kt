package com.sonder.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sonder.app.data.local.SonderDatabase
import com.sonder.app.ui.SonderRoot
import com.sonder.app.ui.SonderViewModel
import com.sonder.app.widget.SonderGlanceWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var ready by remember { mutableStateOf(false) }
            var failure by remember { mutableStateOf<String?>(null) }

            // The one-time plaintext -> SQLCipher conversion and any Room
            // migration happen here, off the main thread. Previously the
            // ViewModel constructor did this work on the UI thread, which could
            // freeze the first launch after an update.
            LaunchedEffect(Unit) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        SonderDatabase.getInstance(this@MainActivity)
                    }
                }.onFailure {
                    failure = it.localizedMessage ?: "The vault could not be opened."
                }
                ready = true
            }

            when {
                !ready -> VaultSplash()
                failure != null -> VaultFailure(failure.orEmpty())
                else -> {
                    val viewModel: SonderViewModel = viewModel()
                    SonderRoot(viewModel)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            SonderGlanceWidget.refresh(this@MainActivity)
        }
    }
}

@Composable
private fun VaultSplash() {
    val dark = isSystemInDarkTheme()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.sonder.app.ui.theme.SonderVaultBootColors.background(dark)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "SONDER",
            color = com.sonder.app.ui.theme.SonderVaultBootColors.title(dark),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 7.sp
        )
    }
}

@Composable
private fun VaultFailure(message: String) {
    val dark = isSystemInDarkTheme()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.sonder.app.ui.theme.SonderVaultBootColors.background(dark)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Sonder could not open this vault",
                color = com.sonder.app.ui.theme.SonderVaultBootColors.title(dark),
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
            Text(
                text = "$message\n\nYour data is still on this phone. Reinstall the same " +
                    "build and restore a .sonder backup if this keeps happening.",
                color = com.sonder.app.ui.theme.SonderVaultBootColors.subtitle(dark),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}
