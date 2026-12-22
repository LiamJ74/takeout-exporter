package com.liam.takeout.app

import android.Manifest
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.liam.takeout.app.ui.AppNav
import com.liam.takeout.app.ui.theme.TakeoutTheme

object AppInfo { const val ID = "com.liam.takeout" }

class MainActivity : AppCompatActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0) // transfer progress notification
        setContent {
            TakeoutTheme(Graph.settings) { AppNav(Graph.vm, calculateWindowSizeClass(this).widthSizeClass) }
        }
    }
}
