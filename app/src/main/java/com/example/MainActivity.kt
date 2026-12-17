package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.studio.VasdkStudioScreen
import com.example.studio.VasdkStudioViewModel
import com.example.ui.theme.VasdkStudioTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val viewModel: VasdkStudioViewModel = viewModel()
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      VasdkStudioTheme(darkTheme = uiState.darkTheme) {
        VasdkStudioScreen(state = uiState, viewModel = viewModel)
      }
    }
  }
}
