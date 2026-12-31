package com.onipa.app.presentation.lock

import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp")
class PinScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val attempts = mutableListOf<String>()

    @Test
    fun fourthDigitSubmitsByItself_andAWrongPinClearsTheEntry() {
        compose.setContent {
            PinScreen("Enter PIN", onPinEntered = {
                attempts += it
                "Wrong PIN"
            })
        }
        type("123")
        assertEquals(emptyList<String>(), attempts)
        type("4")
        compose.waitForIdle()
        assertEquals(listOf("1234"), attempts)
        compose.onNodeWithText("Wrong PIN").assertExists()
        compose.onNodeWithContentDescription("0 of 4 digits entered").assertExists()
        type("5678")
        compose.waitForIdle()
        assertEquals(listOf("1234", "5678"), attempts)
    }

    @Test
    fun deleteRemovesTheLastDigit() {
        compose.setContent {
            PinScreen("Enter PIN", onPinEntered = {
                attempts += it
                null
            })
        }
        type("12")
        compose.onNodeWithContentDescription("Delete last digit").performClick()
        type("345")
        compose.waitForIdle()
        assertEquals(listOf("1345"), attempts)
    }

    @Test
    fun keypadIsDisabledWhileWaiting() {
        compose.mainClock.autoAdvance = false
        compose.setContent { PinScreen("Enter PIN", onPinEntered = { null }, retryDelayMillis = { 30_000 }) }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Too many wrong PINs. Try again in 30 seconds.").assertExists()
        compose.onNodeWithText("1").assertIsNotEnabled()
    }

    private fun type(pin: String) = pin.forEach { compose.onNodeWithText(it.toString()).performClick() }
}
