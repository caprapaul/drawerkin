package com.paul.launcher

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h860dp")
class PrivateStoreGuideSheetTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theCopyVariantShowsTheAppsTitleTheExactCommandAndTheThreeSteps() {
        val command = "adb shell pm install-existing --user 11 maps"
        compose.setContent {
            LauncherTheme { PrivateStoreGuideSheet(onSettings = null, onDismiss = {}, copy = PrivateCopy("Maps", command)) }
        }
        compose.onNodeWithText("Copy Maps into your private space").assertIsDisplayed()
        compose.onNodeWithTag(PrivateCopyCommandTag).assertTextEquals(command)
        compose.onNodeWithText("Or get a store into the space, and this menu line installs through it:").assertIsDisplayed()
        compose.onNodeWithText("1. Open the space's settings", substring = true).assertExists()
        compose.onNodeWithText("2. If it offers none", substring = true).assertExists()
        compose.onNodeWithText("3. Lock and unlock the space", substring = true).assertExists()
    }

    @Test
    fun thePlainGuideLeadsWithAdbInstallAndWarnsAboutInstallExisting() {
        compose.setContent {
            LauncherTheme { PrivateStoreGuideSheet(onSettings = null, onDismiss = {}, copy = null) }
        }
        val node = compose.onNodeWithText("2. If it offers none", substring = true)
        node.assertExists()
        val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        val install = text.indexOf("adb install --user <id> <file.apk>")
        val existing = text.indexOf("pm install-existing --user <id> com.android.vending")
        assertTrue(install >= 0)
        assertTrue(existing > install)
        assertTrue(text.contains("may remove it on restart"))
    }
}
