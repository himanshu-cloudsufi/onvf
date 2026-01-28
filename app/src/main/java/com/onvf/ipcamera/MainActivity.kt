package com.onvf.ipcamera

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.ViewModelProvider
import com.onvf.ipcamera.ui.OnvifScreen
import com.onvf.ipcamera.ui.OnvifViewModel
import com.onvf.ipcamera.ui.OnvifViewModelFactory

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: OnvifViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel = ViewModelProvider(
            this,
            OnvifViewModelFactory(applicationContext)
        )[OnvifViewModel::class.java]

        setContent {
            MaterialTheme {
                OnvifScreen(viewModel = viewModel)
            }
        }
    }
}
