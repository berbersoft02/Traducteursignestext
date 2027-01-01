package com.berbersoft.traducteursignestext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SignQuizEngineTest {

    @Test
    fun testCreateDefaultQuizGeneratesQuestionsWithDistinctOptions() {
        val state = SignQuizEngine.createQuiz(random = Random(42))
        assertNotNull(state)
        state!!

        assertEquals(SignQuizEngine.DEFAULT_QUESTION_COUNT, state.totalQuestions)
        assertEquals(0, state.currentIndex)
        assertFalse(state.isCompleted)
        assertEquals(0, state.score)

        for (question in state.questions) {
            assertEquals(SignQuizEngine.OPTION_COUNT, question.options.size)
            assertEquals(question.options.map { it.word }.distinct().size, SignQuizEngine.OPTION_COUNT)
            assertTrue(question.options.any { it.word == question.targetSign.word })
            assertTrue(question.targetSign.category != SignCategory.ALPHABET)
        }
    }

    @Test
    fun testFilteredQuizzesRespectCategoryVideoAndFavorites() {
        val videoQuestionsQuiz = SignQuizEngine.createQuiz(
            category = SignCategory.QUESTIONS,
            videoOnly = true,
            maxQuestions = 5,
            random = Random(7)
        )
        assertNotNull(videoQuestionsQuiz)
        assertTrue(videoQuestionsQuiz!!.questions.all {
            it.targetSign.category == SignCategory.QUESTIONS &&
                SignDictionary.hasVideo(it.targetSign.word)
        })

        // Favorites-only with 2 favorites produces 2 questions but still 4 distinct options each
        val favQuiz = SignQuizEngine.createQuiz(
            favoritesOnly = true,
            allowedWords = setOf("bonjour", "merci"),
            maxQuestions = 8,
            random = Random(9)
        )
        assertNotNull(favQuiz)
        assertEquals(2, favQuiz!!.totalQuestions)
        assertEquals(setOf("bonjour", "merci"), favQuiz.questions.map { it.targetSign.word }.toSet())
        assertTrue(favQuiz.questions.all { it.options.size == SignQuizEngine.OPTION_COUNT })

        // Empty favorites returns null
        val emptyFavQuiz = SignQuizEngine.createQuiz(
            favoritesOnly = true,
            allowedWords = emptySet()
        )
        assertNull(emptyFavQuiz)
    }

    @Test
    fun testQuizScoringStreakCompletionAndRestart() {
        var state = SignQuizEngine.createQuiz(
            category = SignCategory.DAYS,
            maxQuestions = 3,
            random = Random(12)
        )!!

        // Answer Q1 correctly
        val q1Target = state.currentQuestion!!.targetSign.word
        state = SignQuizEngine.submitAnswer(state, q1Target)
        assertTrue(state.isCurrentAnswered)
        assertEquals(true, state.isCurrentCorrect)
        assertEquals(1, state.score)
        assertEquals(1, state.streak)
        assertEquals(1, state.bestStreak)

        // Duplicate submission on same question is ignored
        state = SignQuizEngine.submitAnswer(state, "wrong_word")
        assertEquals(1, state.score)
        assertEquals(q1Target, state.selectedOptionWord)

        // Advance to Q2 and answer wrongly -> streak resets, bestStreak preserved
        state = SignQuizEngine.nextQuestion(state)
        assertEquals(1, state.currentIndex)
        assertFalse(state.isCurrentAnswered)
        val q2Wrong = state.currentQuestion!!.options.first { it.word != state.currentQuestion!!.targetSign.word }.word
        state = SignQuizEngine.submitAnswer(state, q2Wrong)
        assertEquals(false, state.isCurrentCorrect)
        assertEquals(1, state.score)
        assertEquals(0, state.streak)
        assertEquals(1, state.bestStreak)

        // Advance to Q3 and answer correctly -> completes quiz
        state = SignQuizEngine.nextQuestion(state)
        val q3Target = state.currentQuestion!!.targetSign.word
        state = SignQuizEngine.submitAnswer(state, q3Target)
        state = SignQuizEngine.nextQuestion(state)

        assertTrue(state.isCompleted)
        assertEquals(2, state.score)
        assertEquals((2f / 3f) * 100f, state.accuracyPercentage, 0.1f)

        // Restart resets progress and keeps category filter
        val restarted = SignQuizEngine.restart(state, random = Random(99))
        assertFalse(restarted.isCompleted)
        assertEquals(0, restarted.currentIndex)
        assertEquals(0, restarted.score)
        assertEquals(0, restarted.streak)
        assertEquals(SignCategory.DAYS, restarted.categoryFilter)
        assertEquals(3, restarted.totalQuestions)
    }
}
