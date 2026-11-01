package com.arabicuniversal.core.presentation

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.arabicuniversal.core.AppContainer
import com.arabicuniversal.core.ArabicUniversalApp

/** Single ViewModel factory for both apps: `viewModel(factory = AppViewModels.Factory)`. */
object AppViewModels {

    private fun CreationExtras.app(): ArabicUniversalApp = this[APPLICATION_KEY] as ArabicUniversalApp
    private fun CreationExtras.container(): AppContainer = app().container

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            HomeViewModel(c.catalogRepository, c.libraryRepository, c.epgRepository)
        }
        initializer { SearchViewModel(container().catalogRepository) }
        initializer {
            val c = container()
            LibraryViewModel(c.catalogRepository, c.libraryRepository)
        }
        initializer {
            val c = container()
            SportsViewModel(c.catalogRepository, c.libraryRepository, c.reminderScheduler)
        }
        initializer {
            val c = container()
            GuideViewModel(c.catalogRepository, c.epgRepository)
        }
        initializer { PlayerViewModel(app(), container()) }
    }
}
