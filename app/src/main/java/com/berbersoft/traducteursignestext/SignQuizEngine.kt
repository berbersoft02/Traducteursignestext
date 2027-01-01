package com.berbersoft.traducteursignestext

import kotlin.random.Random

/**
 * Single multiple-choice question prompting the learner to identify a sign.
 */
data class SignQuizQuestion(
    val targetSign: SignWord,
    val options: List<SignWord>
)

/**
 * Immutable state for an active or completed LSF practice quiz session.
 */
data class SignQuizState(
    val questions: List<SignQuizQuestion>,
    val currentIndex: Int = 0,
    val selectedOptionWord: String? = null,
    val score: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val isCompleted: Boolean = false,
    val categoryFilter: SignCategory? = null,
    val videoOnlyFilter: Boolean = false,
    val favoritesOnlyFilter: Boolean = false,
    val allowedWordsFilter: Set<String>? = null
) {
    val totalQuestions: Int get() = questions.size

    val currentQuestion: SignQuizQuestion?
        get() = questions.getOrNull(currentIndex)

    val isCurrentAnswered: Boolean
        get() = selectedOptionWord != null

    val isCurrentCorrect: Boolean?
        get() = selectedOptionWord?.let { it == currentQuestion?.targetSign?.word }

    val hasNextQuestion: Boolean
        get() = currentIndex < questions.lastIndex

    val accuracyPercentage: Float
        get() = if (questions.isEmpty()) 0f else (score.toFloat() / questions.size.toFloat()) * 100f
}

/**
 * Pure-Kotlin engine generating and evaluating multiple-choice LSF sign quizzes
 * from [SignDictionary].
 */
object SignQuizEngine {
    const val DEFAULT_QUESTION_COUNT = 8
    const val OPTION_COUNT = 4

    fun createQuiz(
        category: SignCategory? = null,
        videoOnly: Boolean = false,
        favoritesOnly: Boolean = false,
        allowedWords: Set<String>? = null,
        maxQuestions: Int = DEFAULT_QUESTION_COUNT,
        includeAlphabet: Boolean = category == SignCategory.ALPHABET,
        random: Random = Random.Default
    ): SignQuizState? {
        if (maxQuestions <= 0) return null

        val effectiveAllowed = if (favoritesOnly) allowedWords.orEmpty() else allowedWords
        val rawCandidates = SignDictionary.searchSigns(
            category = category,
            videoOnly = videoOnly,
            allowedWords = effectiveAllowed
        ).filter { includeAlphabet || it.category != SignCategory.ALPHABET }

        if (rawCandidates.isEmpty()) return null

        val targets = rawCandidates.shuffled(random).take(maxQuestions)
        val distractorPool = SignDictionary.words
            .distinctBy { it.word }
            .filter { includeAlphabet || it.category != SignCategory.ALPHABET }

        val questions = targets.map { target ->
            val distractors = buildDistractors(
                target = target,
                primaryPool = rawCandidates,
                fallbackPool = distractorPool,
                random = random
            )
            val options = (listOf(target) + distractors).shuffled(random)
            SignQuizQuestion(targetSign = target, options = options)
        }

        return SignQuizState(
            questions = questions,
            categoryFilter = category,
            videoOnlyFilter = videoOnly,
            favoritesOnlyFilter = favoritesOnly,
            allowedWordsFilter = effectiveAllowed
        )
    }

    fun submitAnswer(state: SignQuizState, selectedWord: String): SignQuizState {
        val question = state.currentQuestion ?: return state
        if (state.isCompleted || state.isCurrentAnswered) return state

        val isCorrect = selectedWord == question.targetSign.word
        val nextScore = if (isCorrect) state.score + 1 else state.score
        val nextStreak = if (isCorrect) state.streak + 1 else 0
        val nextBestStreak = maxOf(state.bestStreak, nextStreak)

        return state.copy(
            selectedOptionWord = selectedWord,
            score = nextScore,
            streak = nextStreak,
            bestStreak = nextBestStreak
        )
    }

    fun nextQuestion(state: SignQuizState): SignQuizState {
        if (state.isCompleted || !state.isCurrentAnswered) return state
        return if (state.hasNextQuestion) {
            state.copy(
                currentIndex = state.currentIndex + 1,
                selectedOptionWord = null
            )
        } else {
            state.copy(isCompleted = true)
        }
    }

    fun restart(state: SignQuizState, random: Random = Random.Default): SignQuizState {
        return createQuiz(
            category = state.categoryFilter,
            videoOnly = state.videoOnlyFilter,
            favoritesOnly = state.favoritesOnlyFilter,
            allowedWords = state.allowedWordsFilter,
            maxQuestions = state.questions.size.coerceAtLeast(1),
            includeAlphabet = state.categoryFilter == SignCategory.ALPHABET ||
                state.questions.any { it.targetSign.category == SignCategory.ALPHABET },
            random = random
        ) ?: state.copy(
            currentIndex = 0,
            selectedOptionWord = null,
            score = 0,
            streak = 0,
            bestStreak = 0,
            isCompleted = false
        )
    }

    private fun buildDistractors(
        target: SignWord,
        primaryPool: List<SignWord>,
        fallbackPool: List<SignWord>,
        random: Random
    ): List<SignWord> {
        val needed = OPTION_COUNT - 1
        val chosen = mutableListOf<SignWord>()
        val usedWords = mutableSetOf(target.word)

        fun isValidDistractor(candidate: SignWord): Boolean {
            if (candidate.word in usedWords) return false
            // Avoid offering synonym entries that represent the exact same visual sign
            if (candidate.description.equals(target.description, ignoreCase = true)) return false
            if (!SignDictionary.hasVideo(target.word) &&
                !SignDictionary.hasVideo(candidate.word) &&
                candidate.imageRes == target.imageRes
            ) {
                return false
            }
            return true
        }

        for (pool in listOf(primaryPool, fallbackPool)) {
            if (chosen.size >= needed) break
            for (candidate in pool.shuffled(random)) {
                if (chosen.size >= needed) break
                if (isValidDistractor(candidate)) {
                    chosen.add(candidate)
                    usedWords.add(candidate.word)
                }
            }
        }

        // Last-resort fill if dictionary subset is extremely constrained
        if (chosen.size < needed) {
            for (candidate in fallbackPool.shuffled(random)) {
                if (chosen.size >= needed) break
                if (candidate.word !in usedWords) {
                    chosen.add(candidate)
                    usedWords.add(candidate.word)
                }
            }
        }

        return chosen
    }
}
