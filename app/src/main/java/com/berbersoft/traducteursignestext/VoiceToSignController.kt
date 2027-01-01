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
    val estimatedDurationMs: Long = 0L,
    val playbackTick: Long = 0L,
    val recentQueries: List<String> = emptyList(),
    val isDictionaryOpen: Boolean = false,
    val dictionaryQuery: String = "",
    val selectedCategory: SignCategory? = null,
    val videoOnlyFilter: Boolean = false,
    val favoritesOnlyFilter: Boolean = false,
    val favoriteSigns: Set<String> = emptySet(),
    val dictionaryResults: List<SignWord> = SignDictionary.searchSigns(),
    val quizState: SignQuizState? = null,
    val errorMessage: String? = null
) {
    val hasSequence: Boolean get() = totalTokens > 0
    val currentWord: SignWord? get() = currentToken?.signWord
    val isCurrentSignFavorite: Boolean get() = currentWord?.word in favoriteSigns
}

/**
 * Pure-Kotlin state coordinator connecting natural-language input (voice or text)
 * with [SignTranslationEngine] and [SignSequencePlayer].
 */
class VoiceToSignController(
    initialLanguage: String = "fr",
    private val options: TranslationOptions = TranslationOptions(),
    initialFavorites: Set<String> = emptySet(),
    initialRecentQueries: List<String> = emptyList()
) {
    private var player: SignSequencePlayer? = null

    var uiState: VoiceToSignUiState = VoiceToSignUiState(
        selectedLanguage = normalizeLanguage(initialLanguage),
        favoriteSigns = initialFavorites
            .map { it.trim().lowercase(java.util.Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet(),
        recentQueries = initialRecentQueries
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(java.util.Locale.ROOT) }
            .take(MAX_HISTORY_SIZE)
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
            recentQueries = prependHistory(uiState.recentQueries, trimmed),
            errorMessage = null
        )
        syncPlayerState()
        return result
    }

    fun selectFromHistory(query: String): TranslationResult? {
        return translateInput(query, autoPlay = true)
    }

    fun clearHistory() {
        uiState = uiState.copy(recentQueries = emptyList())
    }

    fun openDictionary() {
        uiState = uiState.copy(
            isDictionaryOpen = true,
            dictionaryResults = queryDictionary()
        )
    }

    fun closeDictionary() {
        uiState = uiState.copy(isDictionaryOpen = false)
    }

    fun startQuiz(
        category: SignCategory? = uiState.selectedCategory,
        videoOnly: Boolean = uiState.videoOnlyFilter,
        favoritesOnly: Boolean = uiState.favoritesOnlyFilter,
        maxQuestions: Int = SignQuizEngine.DEFAULT_QUESTION_COUNT,
        random: kotlin.random.Random = kotlin.random.Random.Default
    ): Boolean {
        val quiz = SignQuizEngine.createQuiz(
            category = category,
            videoOnly = videoOnly,
            favoritesOnly = favoritesOnly,
            allowedWords = if (favoritesOnly) uiState.favoriteSigns else null,
            maxQuestions = maxQuestions,
            random = random
        )
        if (quiz == null) {
            uiState = uiState.copy(
                errorMessage = noQuizSignsMessage(uiState.selectedLanguage)
            )
            return false
        }
        pause()
        uiState = uiState.copy(
            isDictionaryOpen = false,
            quizState = quiz,
            errorMessage = null
        )
        return true
    }

    fun answerQuiz(selectedWord: String) {
        val current = uiState.quizState ?: return
        uiState = uiState.copy(quizState = SignQuizEngine.submitAnswer(current, selectedWord))
    }

    fun nextQuizQuestion() {
        val current = uiState.quizState ?: return
        uiState = uiState.copy(quizState = SignQuizEngine.nextQuestion(current))
    }

    fun restartQuiz(random: kotlin.random.Random = kotlin.random.Random.Default) {
        val current = uiState.quizState ?: return
        uiState = uiState.copy(quizState = SignQuizEngine.restart(current, random))
    }

    fun closeQuiz() {
        uiState = uiState.copy(quizState = null)
    }

    fun setDictionaryQuery(query: String) {
        uiState = uiState.copy(
            dictionaryQuery = query,
            dictionaryResults = queryDictionary(query = query)
        )
    }

    fun setDictionaryCategory(category: SignCategory?) {
        uiState = uiState.copy(
            selectedCategory = category,
            dictionaryResults = queryDictionary(category = category)
        )
    }

    fun toggleVideoOnlyFilter() {
        val nextVideoOnly = !uiState.videoOnlyFilter
        uiState = uiState.copy(
            videoOnlyFilter = nextVideoOnly,
            dictionaryResults = queryDictionary(videoOnly = nextVideoOnly)
        )
    }

    fun toggleFavoritesOnlyFilter() {
        val nextFavoritesOnly = !uiState.favoritesOnlyFilter
        uiState = uiState.copy(
            favoritesOnlyFilter = nextFavoritesOnly,
            dictionaryResults = queryDictionary(favoritesOnly = nextFavoritesOnly)
        )
    }

    fun toggleFavoriteSign(word: String) {
        val key = word.trim().lowercase(java.util.Locale.ROOT)
        if (key.isEmpty()) return
        val nextFavorites = if (key in uiState.favoriteSigns) {
            uiState.favoriteSigns - key
        } else {
            uiState.favoriteSigns + key
        }
        uiState = uiState.copy(
            favoriteSigns = nextFavorites,
            dictionaryResults = queryDictionary(favorites = nextFavorites)
        )
    }

    private fun queryDictionary(
        query: String = uiState.dictionaryQuery,
        category: SignCategory? = uiState.selectedCategory,
        videoOnly: Boolean = uiState.videoOnlyFilter,
        favoritesOnly: Boolean = uiState.favoritesOnlyFilter,
        favorites: Set<String> = uiState.favoriteSigns
    ): List<SignWord> {
        return SignDictionary.searchSigns(
            query = query,
            category = category,
            videoOnly = videoOnly,
            allowedWords = if (favoritesOnly) favorites else null
        )
    }

    fun selectDictionarySign(signWord: SignWord) {
        val token = SignToken(
            sourceText = signWord.word,
            signWord = signWord,
            isFingerspelled = false,
            matchType = MatchType.EXACT
        )
        val result = TranslationResult(
            originalText = signWord.word,
            normalizedText = signWord.word,
            tokens = listOf(token),
            unmatchedWords = emptyList(),
            totalWordsCount = 1,
            translatedWordsCount = 1
        )
        val newPlayer = SignTranslationEngine.createPlayer(
            result = result,
            isLooping = uiState.playerState.isLooping,
            speed = uiState.playerState.speed
        )
        player = newPlayer
        uiState = uiState.copy(
            inputText = signWord.word,
            isListening = false,
            isDictionaryOpen = false,
            translationResult = result,
            recentQueries = prependHistory(uiState.recentQueries, signWord.word),
            errorMessage = null
        )
        syncPlayerState()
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
        if (advanced) {
            uiState = uiState.copy(playbackTick = uiState.playbackTick + 1L)
        }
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
                totalTokens = 0,
                estimatedDurationMs = 0L
            )
        } else {
            uiState = uiState.copy(
                playerState = activePlayer.state,
                currentToken = activePlayer.currentToken,
                totalTokens = activePlayer.size,
                estimatedDurationMs = activePlayer.getEstimatedDurationMs()
            )
        }
    }

    companion object {
        private const val MAX_HISTORY_SIZE = 8
        private val SUPPORTED_LANGUAGES = setOf("fr", "en", "ar", "kab")

        private fun prependHistory(existing: List<String>, query: String): List<String> {
            return (listOf(query) + existing.filterNot { it.equals(query, ignoreCase = true) })
                .take(MAX_HISTORY_SIZE)
        }

        fun quickPhrases(language: String): List<String> = when (normalizeLanguage(language)) {
            "en" -> listOf("Hello", "How are you", "Thank you", "Please", "I don't understand", "Goodbye")
            "ar" -> listOf("مرحبا", "كيف حالك", "شكرا", "من فضلك", "لم أفهم", "مع السلامة")
            "kab" -> listOf("Azul", "Amek tettiliḍ", "Tanemmirt", "Ttxil-k", "Ur fhimeɣ ara", "Ar tufat")
            else -> listOf("Bonjour", "Comment ça va ?", "Merci", "S'il te plaît", "Je n'ai pas compris", "Au revoir")
        }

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

        private fun noQuizSignsMessage(language: String): String = when (language) {
            "en" -> "No signs match the current filters for a quiz"
            "ar" -> "لا توجد إشارات مطابقة للفلاتر الحالية للاختبار"
            "kab" -> "Ulac izamulen i yilemẓiyen-a n ukayad"
            else -> "Aucun signe disponible avec ces filtres pour lancer un quiz"
        }
    }
}
