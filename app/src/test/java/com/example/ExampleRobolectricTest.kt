package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppLanguage
import com.example.localization.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name and developer strings are configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("DocuScan", appName)

        val en = stringsFor(AppLanguage.ENGLISH)
        val bn = stringsFor(AppLanguage.BANGLA)
        assertEquals("Arman Hossen", en.developerName)
        assertEquals("Arman Hossen", bn.developerName)
        assertTrue(bn.scanDocument.isNotBlank())
    }

    @Test
    fun `tessdata eng and ben models and developer photo exist`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assetsList = context.assets.list("tessdata")?.toList().orEmpty()
        assertTrue(assetsList.contains("eng.traineddata"))
        assertTrue(assetsList.contains("ben.traineddata"))
        val drawableResId = context.resources.getIdentifier("developer_arman_hossen", "drawable", context.packageName)
        assertTrue(drawableResId != 0)
    }
}
