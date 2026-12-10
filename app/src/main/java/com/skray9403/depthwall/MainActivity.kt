package com.skray9403.depthwall

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.skray9403.depthwall.ui.DepthWallScreen
import com.skray9403.depthwall.ui.DepthWallViewModel
import com.skray9403.depthwall.ui.theme.DepthWallTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DepthWallTheme {
                val vm: DepthWallViewModel = viewModel()
                DepthWallScreen(viewModel = vm)
            }
        }
    }
}
