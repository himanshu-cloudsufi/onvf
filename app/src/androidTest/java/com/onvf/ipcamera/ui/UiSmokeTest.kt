package com.onvf.ipcamera.ui

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.onvf.ipcamera.MainActivity
import org.junit.Rule
import org.junit.Test

class UiSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsDeviceEntryScreen() {
        composeRule.onNodeWithText("Add Device").assertExists()
        composeRule.onNodeWithText("IP Address / Host").assertExists()
    }
}
