package com.lamart.receptionist

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@LooperMode(LooperMode.Mode.PAUSED)
class SimpleUiTest {
    private var controller: ActivityController<MainActivity>?=null
    @Before fun setup() {
        val c=RuntimeEnvironment.getApplication() as Context
        // Android grants this merged signature permission automatically on install;
        // Robolectric's package manager needs the grant explicitly.
        org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(c.packageName+".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        c.getSharedPreferences("config",Context.MODE_PRIVATE).edit().clear().commit()
        try { androidx.work.WorkManager.getInstance(c) } catch(e: IllegalStateException) {
            androidx.work.WorkManager.initialize(c,androidx.work.Configuration.Builder().setMinimumLoggingLevel(android.util.Log.ERROR).build())
        }
    }
    @After fun cleanup() { controller?.pause()?.stop()?.destroy() }
    private fun start(): MainActivity {
        controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        return controller!!.get()
    }
    private fun children(v: View): List<View> = listOf(v)+(if(v is ViewGroup) (0 until v.childCount).flatMap { children(v.getChildAt(it)) } else emptyList())
    private fun buttons(a: MainActivity)=children(a.window.decorView).filterIsInstance<Button>()
    @Test fun smsSimCheckWorksOnOlderAndroid() { PhoneChecks.simChosen() }
    @Test fun firstLaunchOnlyAsksWhichPhoneThisIs() {
        val a=start();val names=buttons(a).map { it.text.toString() }
        assertTrue(names.contains("This is the MAIN phone"));assertTrue(names.contains("This is the EMPLOYEE phone"))
        assertFalse(names.contains("Outbox"));assertTrue(children(a.window.decorView).filterIsInstance<EditText>().isEmpty())
    }
    @Test fun employeeSetupUsesOnePasteField() {
        val a=start();buttons(a).single { it.text=="This is the EMPLOYEE phone" }.performClick()
        assertEquals(1,children(a.window.decorView).filterIsInstance<EditText>().size)
        assertTrue(buttons(a).any { it.text=="Connect and start" })
    }
    @Test fun mainSetupCombinesSavePermissionsAndStart() {
        val a=start();buttons(a).single { it.text=="This is the MAIN phone" }.performClick()
        assertEquals(2,children(a.window.decorView).filterIsInstance<EditText>().size)
        val names=buttons(a).map { it.text.toString() }
        assertTrue(names.contains("Start receptionist"));assertFalse(names.contains("Save setup"));assertFalse(names.contains("Enable receptionist"))
    }
}
