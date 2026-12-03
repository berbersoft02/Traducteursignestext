package com.berbersoft.traducteursignestext

/**
 * Immutable UI state for the Voice & Text to Sign translation screen.
 */
data class VoiceToSignUiState(
    val inputText: String = "",
    val selectedLanguage: String = "fr",
    val isListening: Boolean = false,
    val isSpeechAvailable: Boolean = true,
    val translationResult: TranslationResult? = null,
    val playerState: PlayerState = PlayerState(),
    val currentToken: SignToken? = null,
    val totalTokens: Int = 0,
    val errorMessage: String? = null
) {
    val hasSequence: Boolean get() = totalTokens > 0
    val currentWord: SignWord? get() = currentToken?.signWord
}

/**
 * Pure-Kotlin state coordinator connecting natural-language input (voice or text)
 * with [SignTranslationEngine] and [SignSequencePlayer].
 */
class VoiceToSignController(
    initialLanguage: String = "fr",
    private val options: TranslationOptions = TranslationOptions()
) {
    private var player: SignSequencePlayer? = null

    var uiState: VoiceToSignUiState = VoiceToSignUiState(
        selectedLanguage = normalizeLanguage(initialLanguage)
    )
        private set

    fun setLanguage(language: String) {
        uiState = uiState.copy(selectedLanguage = normalizeLanguage(language))
    }

    fun setSpeechAvailable(available: Boolean) {
        uiState = uiState.copy(isSpeechAvailable = available)
    }

    fun setListening(listening: Boolean) {
        uiState = uiState.copy(
            isListening = listening,
            errorMessage = if (listening) null else uiState.errorMessage
        )
    }

    fun setError(message: String?) {
        uiState = uiState.copy(errorMessage = message, isListening = false)
    }

    fun updateInputText(text: String) {
        uiState = uiState.copy(
            inputText = text,
            errorMessage = null
        )
    }

    /**
     * Translates [text] into a sign sequence and initializes [SignSequencePlayer].
     * Preserves existing loop and playback speed settings across translations.
     */
    fun translateInput(
        text: String = uiState.inputText,
        autoPlay: Boolean = true
    ): TranslationResult? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            player = null
            uiState = uiState.copy(
                inputText = text,
                isListening = false,
                translationResult = null,
                playerState = PlayerState(
                    isLooping = uiState.playerState.isLooping,
                    speed = uiState.playerState.speed
                ),
                currentToken = null,
                totalTokens = 0,
                errorMessage = emptyInputMessage(uiState.selectedLanguage)
            )
            return null
        }

        val result = SignTranslationEngine.translateSentence(trimmed, options)
        if (!result.isSuccessful) {
            player = null
            uiState = uiState.copy(
                inputText = trimmed,
                isListening = false,
                translationResult = result,
                playerState = PlayerState(
                    isLooping = uiState.playerState.isLooping,
                    speed = uiState.playerState.speed
                ),
                currentToken = null,
                totalTokens = 0,
                errorMessage = noSignFoundMessage(uiState.selectedLanguage, trimmed)
            )
            return result
        }

        val newPlayer = SignTranslationEngine.createPlayer(
            result = result,
            isLooping = uiState.playerState.isLooping,
            speed = uiState.playerState.speed
        )
        if (autoPlay && result.tokens.size > 1) {
            newPlayer.play()
        }
        player = newPlayer
        uiState = uiState.copy(
            inputText = trimmed,
            isListening = false,
            translationResult = result,
            errorMessage = null
        )
        syncPlayerState()
        return result
    }

    fun play() {
        val activePlayer = player ?: return
        activePlayer.play()
        syncPlayerState()
    }

    fun pause() {
        val activePlayer = player ?: return
        activePlayer.pause()
        syncPlayerState()
    }

    fun togglePlayPause() {
        val activePlayer = player ?: return
        if (activePlayer.state.isPlaying) {
            activePlayer.pause()
        } else {
            activePlayer.play()
        }
        syncPlayerState()
    }

    fun next(): Boolean {
        val activePlayer = player ?: return false
        val moved = activePlayer.next()
        syncPlayerState()
        return moved
    }

    fun previous(): Boolean {
        val activePlayer = player ?: return false
        val moved = activePlayer.previous()
        syncPlayerState()
        return moved
    }

    fun restart() {
        val activePlayer = player ?: return
        activePlayer.restart()
        syncPlayerState()
    }

    fun seekTo(index: Int): Boolean {
        val activePlayer = player ?: return false
        val sought = activePlayer.seekTo(index)
        syncPlayerState()
        return sought
    }

    fun toggleLoop() {
        val activePlayer = player
        if (activePlayer != null) {
            activePlayer.toggleLoop()
            syncPlayerState()
        } else {
            uiState = uiState.copy(
                playerState = uiState.playerState.copy(isLooping = !uiState.playerState.isLooping)
            )
        }
    }

    fun setSpeed(speed: Float) {
        val activePlayer = player
        if (activePlayer != null) {
            activePlayer.setSpeed(speed)
            syncPlayerState()
        } else {
            val tmp = SignSequencePlayer(emptyList())
            tmp.setSpeed(speed)
            uiState = uiState.copy(
                playerState = uiState.playerState.copy(speed = tmp.state.speed)
            )
        }
    }

    fun cycleSpeed() {
        val nextSpeed = when {
            uiState.playerState.speed < 0.75f -> 0.75f
            uiState.playerState.speed < 1.0f -> 1.0f
            uiState.playerState.speed < 1.25f -> 1.25f
            uiState.playerState.speed < 1.5f -> 1.5f
            else -> 0.5f
        }
        setSpeed(nextSpeed)
    }

    /**
     * Advances sequence playback on a timer tick while playing.
     * Returns true if playback advanced to another sign and remains active.
     */
    fun onAutoAdvanceTick(): Boolean {
        val activePlayer = player ?: return false
        if (!activePlayer.state.isPlaying) return false
        val advanced = activePlayer.next()
        syncPlayerState()
        return advanced && activePlayer.state.isPlaying
    }

    fun getCurrentTokenDurationMs(
        baseStaticDurationMs: Long = 2000L,
        baseVideoDurationMs: Long = 3500L
    ): Long {
        val activePlayer = player ?: return baseStaticDurationMs
        val token = activePlayer.currentToken ?: return baseStaticDurationMs
        return activePlayer.getTokenDurationMs(token, baseStaticDurationMs, baseVideoDurationMs)
    }

    fun reset() {
        player = null
        uiState = uiState.copy(
            inputText = "",
            isListening = false,
            translationResult = null,
            playerState = PlayerState(
                isLooping = uiState.playerState.isLooping,
                speed = uiState.playerState.speed
            ),
            currentToken = null,
            totalTokens = 0,
            errorMessage = null
        )
    }

    private fun syncPlayerState() {
        val activePlayer = player
        if (activePlayer == null) {
            uiState = uiState.copy(
                currentToken = null,
                totalTokens = 0
            )
        } else {
            uiState = uiState.copy(
                playerState = activePlayer.state,
                currentToken = activePlayer.currentToken,
                totalTokens = activePlayer.size
            )
        }
    }

    companion object {
        private val SUPPORTED_LANGUAGES = setOf("fr", "en", "ar", "kab")

        fun normalizeLanguage(language: String): String {
            val normalized = language.lowercase().trim()
            return if (normalized in SUPPORTED_LANGUAGES) normalized else "fr"
        }

        private fun emptyInputMessage(language: String): String = when (language) {
            "en" -> "Please speak or type a phrase to translate"
            "ar" -> "يرجى التحدث أو كتابة عبارة للترجمة"
            "kab" -> "Mmeslay neɣ aru tafyirt i tsuqilt"
            else -> "Veuillez parler ou saisir une phrase à traduire"
        }

        private fun noSignFoundMessage(language: String, query: String): String = when (language) {
            "en" -> "No sign found for \"$query\""
            "ar" -> "لم يتم العثور على إشارة لـ \"$query\""
            "kab" -> "Ulac azamul i \"$query\""
            else -> "Aucun signe trouvé pour « $query »"
        }
    }
}
