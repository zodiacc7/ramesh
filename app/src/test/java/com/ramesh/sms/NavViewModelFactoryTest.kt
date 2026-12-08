package com.ramesh.sms

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.test.core.app.ApplicationProvider
import com.ramesh.sms.ui.util.withApplicationExtra
import com.ramesh.sms.ui.viewmodel.FilterStudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The crash 1.1.1.01 shipped with: opening Filter Studio threw
 * `IllegalArgumentException: CreationExtras must have an application by APPLICATION_KEY`.
 *
 * The Navigation 3 ViewModel-store entry decorator builds its extras from the entry owner, and that
 * owner supplies no application. Every AndroidViewModel opened from an entry needs the extra put
 * back; these tests pin both halves — the failure without it, and the fix.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavViewModelFactoryTest {

    class TestAndroidViewModel(application: Application) : AndroidViewModel(application)

    private class FakeNavEntryOwner : ViewModelStoreOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry.createUnsafe(this)
        private val controller = SavedStateRegistryController.create(this).apply { performAttach() }
        override val viewModelStore = ViewModelStore()
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

        init {
            enableSavedStateHandles()
        }
    }

    @Test
    fun navEntryExtrasWithoutApplicationFailAndTheHelperFixesThem() {
        val owner = FakeNavEntryOwner()
        val navExtras = MutableCreationExtras().apply {
            set(SAVED_STATE_REGISTRY_OWNER_KEY, owner)
            set(VIEW_MODEL_STORE_OWNER_KEY, owner)
            set(ViewModelProvider.VIEW_MODEL_KEY, "filter_studio")
        }
        val factory = SavedStateViewModelFactory()

        // This is what the decorator hands over; it is the exact production crash.
        assertThrows(IllegalArgumentException::class.java) {
            factory.create(TestAndroidViewModel::class.java, navExtras)
        }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val fixed = withApplicationExtra(navExtras, app)
        val created = factory.create(TestAndroidViewModel::class.java, fixed)
        assertSame(app, created.getApplication<Application>())
        assertSame(owner, fixed[SAVED_STATE_REGISTRY_OWNER_KEY])
        assertSame(owner, fixed[VIEW_MODEL_STORE_OWNER_KEY])
        assertEquals("filter_studio", fixed[ViewModelProvider.VIEW_MODEL_KEY])
    }

    @Test
    fun helperLeavesAnExistingApplicationAlone() {
        val existing = ApplicationProvider.getApplicationContext<Application>()
        val other = Application()
        val base = MutableCreationExtras().apply {
            set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, existing)
        }

        val result = withApplicationExtra(base, other)

        assertSame(base, result)
        assertSame(existing, result[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
    }

    @Test
    fun filterStudioViewModelCanBeBuiltFromNavEntryExtras() {
        // End-to-end for the screen that crashed: with the helper, the real ViewModel is created.
        val owner = FakeNavEntryOwner()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val extras = withApplicationExtra(
            MutableCreationExtras().apply {
                set(SAVED_STATE_REGISTRY_OWNER_KEY, owner)
                set(VIEW_MODEL_STORE_OWNER_KEY, owner)
                // SavedStateViewModelFactory requires the key when it is called directly; the
                // ViewModelProvider that the decorator installs always supplies it.
                set(ViewModelProvider.VIEW_MODEL_KEY, "filter_studio")
            },
            app
        )

        val viewModel = SavedStateViewModelFactory(app, owner)
            .create(FilterStudioViewModel::class.java, extras)

        assertNotNull(viewModel)
        assertSame(app, viewModel.getApplication<Application>())
    }
}
