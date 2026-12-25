package com.mxt.anitrend.viewmodel

/** Immutable raw preference values for the Appearance settings category. */
data class AppearanceSettingsUiState(
    val theme: String,
    val language: String,
    val listViewStyle: String,
)
