package com.docframe.gallery.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docframe.gallery.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Privacy Policy") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            ) {
                Text(
                    text = "DocFrame is 100% offline. It does not even request the Android INTERNET permission, so your photos can never leave your device.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(16.dp)
                )
            }

            PolicySection(
                title = "1. Zero Data Collection",
                body = "We do not run servers, collect analytics, serve ads, use crash trackers, or transmit any photos, filenames, metadata, or diagnostics off your device."
            )

            PolicySection(
                title = "2. Minimal Folder Access (SAF Only)",
                body = "DocFrame uses Android's Storage Access Framework (SAF) to request read-only access strictly to the folder(s) you manually pick. It does not request broad storage permissions such as READ_MEDIA_IMAGES or MANAGE_EXTERNAL_STORAGE."
            )

            PolicySection(
                title = "3. Local Gallery Exports",
                body = "When you save photos manually or enable Auto-Save / Quick Save, DocFrame writes copies strictly into your device's public Pictures/DocPhotoGallery album using Android MediaStore APIs."
            )

            PolicySection(
                title = "4. Local Cache & Control",
                body = "Downsampled thumbnails and export history are stored privately inside app storage for fast scrolling and duplicate prevention. You can disconnect folders, clear the thumbnail cache, or uninstall DocFrame at any time."
            )

            PolicySection(
                title = "5. Notifications",
                body = "If you enable Quick Save Notification mode on Android 13+, DocFrame requests the POST_NOTIFICATIONS permission solely to show silent, local alerts with a one-tap Save All button."
            )

            PolicySection(
                title = "6. Independence Notice",
                body = stringResource(R.string.disclaimer_short)
            )

            Text(
                text = "Last updated: December 2026",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun PolicySection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
