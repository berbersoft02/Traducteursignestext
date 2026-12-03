package com.berbersoft.traducteursignestext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceToSignControllerTest {

    @Test
    fun testInitialStateAndLanguageNormalization() {
        val controller = VoiceToSignController(initialLanguage = "EN")
        assertEquals("en", controller.uiState.selectedLanguage)
        assertTrue(controller.uiState.isSpeechAvailable)
        assertFalse(controller.uiState.hasSequence)
        assertNull(controller.uiState.currentWord)

        controller.setLanguage("kab")
        assertEquals("kab", controller.uiState.selectedLanguage)

        // Unsupported language falls back to French
        controller.setLanguage("es")
        assertEquals("fr", controller.uiState.selectedLanguage)
    }

    @Test
    fun testTranslateSentenceInitializesSequenceAndAutoPlays() {
        val controller = VoiceToSignController()
        val result = controller.translateInput("Bonjour, comment ça va ? Merci !")

        assertNotNull(result)
        assertTrue(controller.uiState.hasSequence)
        assertEquals(3, controller.uiState.totalTokens)
        assertEquals("bonjour", controller.uiState.currentWord?.word)
        assertTrue(controller.uiState.playerState.isPlaying)
        assertNull(controller.uiState.errorMessage)

        // Auto-advance ticks through the sequence and stops at the end
        assertTrue(controller.onAutoAdvanceTick())
        assertEquals("ça va", controller.uiState.currentWord?.word)
        assertTrue(controller.onAutoAdvanceTick())
        assertEquals("merci", controller.uiState.currentWord?.word)
        assertFalse(controller.onAutoAdvanceTick())
        assertTrue(controller.uiState.playerState.isCompleted)
        assertFalse(controller.uiState.playerState.isPlaying)
    }

    @Test
    fun testSingleWordTranslationDoesNotAutoPlay() {
        val controller = VoiceToSignController()
        controller.translateInput("merci", autoPlay = true)

        assertTrue(controller.uiState.hasSequence)
        assertEquals(1, controller.uiState.totalTokens)
        assertEquals("merci", controller.uiState.currentWord?.word)
        assertFalse(controller.uiState.playerState.isPlaying)
    }

    @Test
    fun testFingerspellingFallbackAndPlaybackControls() {
        val controller = VoiceToSignController()
        controller.translateInput("Karim", autoPlay = false)

        assertEquals(5, controller.uiState.totalTokens)
        assertEquals("lettre k", controller.uiState.currentWord?.word)
        assertTrue(controller.uiState.currentToken?.isFingerspelled == true)

        assertTrue(controller.seekTo(2))
        assertEquals("lettre r", controller.uiState.currentWord?.word)

        assertTrue(controller.previous())
        assertEquals("lettre a", controller.uiState.currentWord?.word)

        assertTrue(controller.next())
        assertEquals("lettre r", controller.uiState.currentWord?.word)

        controller.togglePlayPause()
        assertTrue(controller.uiState.playerState.isPlaying)
        controller.togglePlayPause()
        assertFalse(controller.uiState.playerState.isPlaying)

        controller.restart()
        assertEquals(0, controller.uiState.playerState.currentIndex)
    }

    @Test
    fun testLoopAndSpeedPreferencesPersistAcrossTranslations() {
        val controller = VoiceToSignController()
        controller.toggleLoop()
        controller.setSpeed(1.5f)

        controller.translateInput("bonjour merci")
        assertTrue(controller.uiState.playerState.isLooping)
        assertEquals(1.5f, controller.uiState.playerState.speed, 0.01f)

        // Looping wraps back to index 0
        assertTrue(controller.onAutoAdvanceTick())
        assertEquals(1, controller.uiState.playerState.currentIndex)
        assertTrue(controller.onAutoAdvanceTick())
        assertEquals(0, controller.uiState.playerState.currentIndex)

        // Cycle speed wraps from 1.5 -> 0.5 -> 0.75
        controller.cycleSpeed()
        assertEquals(0.5f, controller.uiState.playerState.speed, 0.01f)
        controller.cycleSpeed()
        assertEquals(0.75f, controller.uiState.playerState.speed, 0.01f)
    }

    @Test
    fun testEmptyAndUnmatchedInputProducesLocalizedErrors() {
        val controller = VoiceToSignController(
            initialLanguage = "en",
            options = TranslationOptions(enableFingerspellingFallback = false)
        )

        assertNull(controller.translateInput("   "))
        assertNotNull(controller.uiState.errorMessage)
        assertFalse(controller.uiState.hasSequence)

        val unmatched = controller.translateInput("xyzunknown")
        assertNotNull(unmatched)
        assertFalse(unmatched!!.isSuccessful)
        assertNotNull(controller.uiState.errorMessage)
        assertTrue(controller.uiState.errorMessage!!.contains("xyzunknown"))
    }

    @Test
    fun testTokenDurationAndReset() {
        val controller = VoiceToSignController()
        controller.translateInput("bonjour apprendre", autoPlay = false)

        // "bonjour" is static (2000ms), "apprendre" is video (3500ms)
        assertEquals(2000L, controller.getCurrentTokenDurationMs())
        controller.next()
        assertEquals(3500L, controller.getCurrentTokenDurationMs())

        controller.setSpeed(2.0f)
        assertEquals(1750L, controller.getCurrentTokenDurationMs())

        controller.setSpeechAvailable(false)
        assertFalse(controller.uiState.isSpeechAvailable)

        controller.reset()
        assertFalse(controller.uiState.hasSequence)
        assertEquals("", controller.uiState.inputText)
        assertNull(controller.uiState.currentToken)
        assertNull(controller.uiState.errorMessage)
    }
}
