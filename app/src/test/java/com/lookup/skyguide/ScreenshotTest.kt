package com.lookup.skyguide

import android.app.Application
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.lookup.skyguide.sensors.OrientationTracker
import com.lookup.skyguide.ui.SkyScreen
import com.lookup.skyguide.ui.SkyTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Capture d'écran du rendu du ciel : `SKY_SHOT=/chemin/dossier ./gradlew testDebugUnitTest --tests '*ScreenshotTest*'` */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    @Test fun skyView() {
        val dir = System.getenv("SKY_SHOT")
        assumeTrue(dir != null)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = SkyViewModel(app)
        val tracker = OrientationTracker(app)
        rule.setContent { SkyTheme { SkyScreen(vm, tracker) } }
        // laisse le catalogue se charger
        for (i in 0 until 100) { Thread.sleep(100); rule.mainClock.advanceTimeBy(100); if (vm.catalog != null) break }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "sky.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREENSHOT ${bmp.width}x${bmp.height}")
    }
}
