package com.softwiredtech.dashpilot

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.softwiredtech.dashpilot.datamodel.dash.isOnboardingCompleted
import com.softwiredtech.dashpilot.datamodel.dash.setOnboardingCompleted
import com.softwiredtech.dashpilot.viewmodel.ConnectionViewModel
import com.softwiredtech.dashpilot.viewmodel.ConnectionViewModel.StartupRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingStartupTest {
    @Test fun completedOnboardingDoesNotReplayOnTheRetainedViewModel() {
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                super.getSharedPreferences("onboarding_test", mode)
        }
        setOnboardingCompleted(context, false)
        val vm = ConnectionViewModel()
        vm.runStartupDiscovery(context, hasBlePermission = false)
        assertEquals(StartupRoute.ONBOARDING_DASHKIT, vm.startupTarget.value.route)

        vm.completeOnboarding(context)
        vm.runStartupDiscovery(context, hasBlePermission = false)

        assertTrue(isOnboardingCompleted(context))
        assertEquals(StartupRoute.DEFAULT, vm.startupTarget.value.route)
    }
}
