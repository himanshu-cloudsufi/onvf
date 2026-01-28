package com.onvf.ipcamera.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun OnvifScreen(viewModel: OnvifViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state.screen) {
        Screen.DEVICE_ENTRY -> DeviceEntryScreen(
            state = state,
            onHostChange = viewModel::updateHost,
            onPortChange = viewModel::updatePort,
            onUsernameChange = viewModel::updateUsername,
            onPasswordChange = viewModel::updatePassword,
            onConnect = viewModel::connectAndLoadProfiles,
            onShowLogs = viewModel::showLogs
        )
        Screen.PROFILE_LIST -> ProfileListScreen(
            state = state,
            onSelectProfile = viewModel::selectProfile,
            onBack = viewModel::backToDeviceEntry,
            onShowLogs = viewModel::showLogs
        )
        Screen.LIVE_VIEW -> LiveViewScreen(
            state = state,
            onBack = viewModel::backToProfiles,
            onShowLogs = viewModel::showLogs
        )
        Screen.LOGS -> LogsScreen(
            state = state,
            onBack = viewModel::closeLogs
        )
    }
}
