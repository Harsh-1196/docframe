package com.docframe.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.docframe.gallery.ui.navigation.DocFrameNavGraph
import com.docframe.gallery.ui.theme.DocFrameTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val container = (application as DocFrameApplication).container

        setContent {
            DocFrameTheme {
                DocFrameNavGraph(container = container)
            }
        }
    }
}
