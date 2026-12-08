package com.ramesh.sms.ui.util

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Makes sure [CreationExtras] carries [ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY].
 *
 * The Navigation 3 ViewModel-store entry decorator builds its extras from the entry's own owner,
 * and that owner has no application to offer. Any [AndroidViewModel] created from those extras
 * fails with `IllegalArgumentException: CreationExtras must have an application by
 * APPLICATION_KEY` — which is exactly how the Filter Studio screen crashed in 1.1.1.01.
 *
 * Existing extras are left untouched: an owner that does supply an application wins.
 */
@PublishedApi
internal fun withApplicationExtra(
    baseExtras: CreationExtras,
    application: Application
): CreationExtras {
    if (baseExtras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] != null) {
        return baseExtras
    }
    return MutableCreationExtras(baseExtras).apply {
        set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, application)
    }
}

/**
 * Resolves an [AndroidViewModel] scoped to the current [LocalViewModelStoreOwner], supplying the
 * [Application] when the owner (a Navigation 3 entry) does not.
 */
@Composable
inline fun <reified VM : AndroidViewModel> applicationViewModel(
    key: String? = null
): VM {
    val owner = checkNotNull(LocalViewModelStoreOwner.current) {
        "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner"
    }
    val application = LocalContext.current.applicationContext as? Application
    val baseExtras = (owner as? HasDefaultViewModelProviderFactory)
        ?.defaultViewModelCreationExtras
        ?: CreationExtras.Empty
    val extras = remember(baseExtras, application) {
        if (application != null) withApplicationExtra(baseExtras, application) else baseExtras
    }
    return viewModel(
        viewModelStoreOwner = owner,
        key = key,
        extras = extras
    )
}
