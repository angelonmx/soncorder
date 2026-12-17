package com.angelonmx.soncorder.ui.editing.plugins_list.viewmodel

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import com.angelonmx.soncorder.data.plugins.PluginsRepository
import javax.inject.Inject

@HiltViewModel
class PluginsListViewModel @Inject constructor(
    private val repo: PluginsRepository,
) : ViewModel() {

    fun get() = repo.list

}