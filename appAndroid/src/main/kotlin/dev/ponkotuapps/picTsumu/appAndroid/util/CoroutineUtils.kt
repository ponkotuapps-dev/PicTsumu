package dev.ponkotuapps.picTsumu.appAndroid.util

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.isActive

val ViewModel.isActive: Boolean
    get() = viewModelScope.isActive
