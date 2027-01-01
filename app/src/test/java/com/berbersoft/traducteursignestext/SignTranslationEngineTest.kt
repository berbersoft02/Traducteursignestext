package com.berbersoft.traducteursignestext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignTranslationEngineTest {

    @Test
    fun testNormalizeTextHandling() {
        val raw = "  Bonjour,  C'EST   Merveilleux !??  "
        val normalized = SignTranslationEngine.normalize(raw)
        assertEquals("bonjour c'est merveilleux", normalized)

        val curlyQuotes = "« Bonjour » et ‘merci’"
        val cleanedQuotes = SignTranslationEngine.normalize(curlyQuotes)
        assertEquals("bonjour et merci", cleanedQuotes)
    }

    @Test
    fun testTranslateSingleWordExactAndSynonym() {
        // Exact French word
        val resultBonjour = SignTranslationEngine.translateSentence("bonjour")
        assertTrue(resultBonjour.isSuccessful)
        assertEquals(1, resultBonjour.tokens.size)
        assertEquals("bonjour", resultBonjour.tokens[0].signWord.word)
        assertEquals(MatchType.EXACT, resultBonjour.tokens[0].matchType)
        assertFalse(resultBonjour.tokens[0].isFingerspelled)
        assertEquals(100f, resultBonjour.coveragePercentage, 0.01f)

        // English synonym
        val resultHello = SignTranslationEngine.translateSentence("hello")
        assertTrue(resultHello.isSuccessful)
        assertEquals(1, resultHello.tokens.size)
        assertEquals("bonjour", resultHello.tokens[0].signWord.word)
        assertEquals(MatchType.SYNONYM, resultHello.tokens[0].matchType)

        // Arabic synonym
        val resultShukran = SignTranslationEngine.translateSentence("شكرا")
        assertTrue(resultShukran.isSuccessful)
        assertEquals(1, resultShukran.tokens.size)
        assertEquals("merci", resultShukran.tokens[0].signWord.word)
        assertEquals(MatchType.SYNONYM, resultShukran.tokens[0].matchType)
    }

    @Test
    fun testTranslateCompoundPhrasesGreedyMatching() {
        // Compound expression "au revoir"
        val resultAuRevoir = SignTranslationEngine.translateSentence("au revoir")
        assertEquals(1, resultAuRevoir.tokens.size)
        assertEquals("au revoir", resultAuRevoir.tokens[0].signWord.word)
        assertEquals(MatchType.COMPOUND_PHRASE, resultAuRevoir.tokens[0].matchType)
        assertEquals(2, resultAuRevoir.totalWordsCount)
        assertEquals(2, resultAuRevoir.translatedWordsCount)
        assertEquals(100f, resultAuRevoir.coveragePercentage, 0.01f)

        // Compound expression "s'il te plait"
        val resultStp = SignTranslationEngine.translateSentence("s'il te plait")
        assertEquals(1, resultStp.tokens.size)
        assertEquals(MatchType.COMPOUND_PHRASE, resultStp.tokens[0].matchType)

        // Compound expression "c'est bon"
        val resultCestBon = SignTranslationEngine.translateSentence("c'est bon")
        assertEquals(1, resultCestBon.tokens.size)
        assertEquals("c'est bon", resultCestBon.tokens[0].signWord.word)
        assertEquals(MatchType.COMPOUND_PHRASE, resultCestBon.tokens[0].matchType)
    }

    @Test
    fun testTranslateFullSentenceWithCompoundPhrasesAndWords() {
        val sentence = "Bonjour, comment ça va ? Merci, au revoir !"
        val result = SignTranslationEngine.translateSentence(sentence)

        assertTrue(result.isSuccessful)
        assertTrue(result.isFullCoverage)
        assertEquals(0, result.unmatchedWords.size)

        // Should produce: bonjour, ça va, merci, au revoir
        val words = result.tokens.map { it.signWord.word }
        assertEquals(listOf("bonjour", "ça va", "merci", "au revoir"), words)
    }

    @Test
    fun testFingerspellingFallbackForUnrecognizedWords() {
        val unknownName = "Karim"
        val result = SignTranslationEngine.translateSentence(unknownName)

        assertTrue(result.isSuccessful)
        assertTrue(result.hasFingerspelling)
        assertEquals(5, result.tokens.size)

        val letters = result.tokens.map { it.sourceText }
        assertEquals(listOf("k", "a", "r", "i", "m"), letters)
        assertTrue(result.tokens.all { it.isFingerspelled && it.matchType == MatchType.FINGERSPELLED })

        // Accent handling in fingerspelling (Saïd -> s, a, i, d)
        val fingerspelledSaid = SignTranslationEngine.fingerspellWord("Saïd")
        assertEquals(4, fingerspelledSaid.size)
        assertEquals(listOf("s", "a", "i", "d"), fingerspelledSaid.map { it.sourceText })
    }

    @Test
    fun testFingerspellingDisabledFallback() {
        val options = TranslationOptions(enableFingerspellingFallback = false)
        val result = SignTranslationEngine.translateSentence("Karim", options)

        assertFalse(result.isSuccessful)
        assertEquals(0, result.tokens.size)
        assertEquals(listOf("karim"), result.unmatchedWords)
        assertEquals(0f, result.coveragePercentage, 0.01f)
    }

    @Test
    fun testBlankAndPunctuationOnlyInputs() {
        val blankResult = SignTranslationEngine.translateSentence("   ")
        assertFalse(blankResult.isSuccessful)
        assertEquals(0, blankResult.tokens.size)
        assertEquals(0, blankResult.totalWordsCount)

        val punctResult = SignTranslationEngine.translateSentence("!??,,...")
        assertFalse(punctResult.isSuccessful)
        assertEquals(0, punctResult.tokens.size)
    }

    @Test
    fun testGetCategorySummary() {
        val sentence = "bonjour merci manger"
        val result = SignTranslationEngine.translateSentence(sentence)
        val summary = SignTranslationEngine.getCategorySummary(result.tokens)

        assertEquals(2, summary[SignCategory.BASIC])
        assertEquals(1, summary[SignCategory.ACTIONS])
    }

    @Test
    fun testSignSequencePlayerNavigationAndStateTransitions() {
        val sentence = "bonjour merci au revoir"
        val result = SignTranslationEngine.translateSentence(sentence)
        val player = SignTranslationEngine.createPlayer(result)

        assertEquals(3, player.size)
        assertEquals(0, player.state.currentIndex)
        assertFalse(player.state.isPlaying)
        assertFalse(player.hasPrevious)
        assertTrue(player.hasNext)
        assertEquals("bonjour", player.currentSignWord?.word)

        // Start playback
        player.play()
        assertTrue(player.state.isPlaying)

        // Step forward
        val advanced = player.next()
        assertTrue(advanced)
        assertEquals(1, player.state.currentIndex)
        assertEquals("merci", player.currentSignWord?.word)
        assertTrue(player.hasPrevious)
        assertTrue(player.hasNext)

        // Step forward to last item
        player.next()
        assertEquals(2, player.state.currentIndex)
        assertEquals("au revoir", player.currentSignWord?.word)
        assertFalse(player.hasNext)

        // Next at end should complete and stop
        val movedPastEnd = player.next()
        assertFalse(movedPastEnd)
        assertTrue(player.state.isCompleted)
        assertFalse(player.state.isPlaying)

        // Play from completed restarts
        player.play()
        assertEquals(0, player.state.currentIndex)
        assertTrue(player.state.isPlaying)
        assertFalse(player.state.isCompleted)
    }

    @Test
    fun testSignSequencePlayerLoopingAndSpeed() {
        val sentence = "bonjour merci"
        val result = SignTranslationEngine.translateSentence(sentence)
        val player = SignTranslationEngine.createPlayer(result)

        player.toggleLoop()
        assertTrue(player.state.isLooping)

        // Next wraps around
        player.next() // index 1
        assertEquals(1, player.state.currentIndex)
        player.next() // index 0 (wrapped)
        assertEquals(0, player.state.currentIndex)

        // Previous wraps around
        player.previous() // index 1 (wrapped)
        assertEquals(1, player.state.currentIndex)

        // Speed setting and duration estimation
        player.setSpeed(1.5f)
        assertEquals(1.5f, player.state.speed, 0.01f)

        val durationMs = player.getEstimatedDurationMs(baseStaticDurationMs = 2000L, baseVideoDurationMs = 3000L)
        assertTrue(durationMs > 0L)
    }

    @Test
    fun testSignSequencePlayerSeekAndRestart() {
        val sentence = "bonjour merci au revoir"
        val result = SignTranslationEngine.translateSentence(sentence)
        val player = SignTranslationEngine.createPlayer(result)

        assertTrue(player.seekTo(2))
        assertEquals(2, player.state.currentIndex)
        assertEquals("au revoir", player.currentSignWord?.word)

        assertFalse(player.seekTo(99)) // Invalid index
        assertEquals(2, player.state.currentIndex)

        player.restart()
        assertEquals(0, player.state.currentIndex)
    }

    @Test
    fun testSixWordCompoundPhraseAndTokenDuration() {
        val result = SignTranslationEngine.translateSentence("Je suis content de te rencontrer !")
        assertTrue(result.isSuccessful)
        assertEquals(1, result.tokens.size)
        assertEquals("je suis content de te rencontrer", result.tokens[0].signWord.word)
        assertEquals(MatchType.COMPOUND_PHRASE, result.tokens[0].matchType)

        val player = SignTranslationEngine.createPlayer(result, speed = 1.0f)
        val token = player.currentToken!!
        assertEquals(3500L, player.getTokenDurationMs(token))

        player.setSpeed(2.0f)
        assertEquals(1750L, player.getTokenDurationMs(token))
    }

    @Test
    fun testFrenchElisionFallbackPreservesCompoundPhrases() {
        val result = SignTranslationEngine.translateSentence("Aujourd'hui à l'école en cas d'urgence")
        assertTrue(result.isSuccessful)

        val resolvedWords = result.tokens.map { it.signWord.word }
        assertTrue(resolvedWords.contains("aujourd'hui"))
        assertTrue(resolvedWords.contains("école"))
        assertTrue(resolvedWords.contains("urgence"))

        val ecoleToken = result.tokens.first { it.signWord.word == "école" }
        assertEquals(MatchType.SYNONYM, ecoleToken.matchType)
        assertFalse(ecoleToken.isFingerspelled)

        // Existing compound phrases with apostrophes must still match as COMPOUND_PHRASE
        val ceNestPasBon = SignTranslationEngine.translateSentence("ce n'est pas bon")
        assertEquals(1, ceNestPasBon.tokens.size)
        assertEquals("ce n'est pas bon", ceNestPasBon.tokens.first().signWord.word)
        assertEquals(MatchType.COMPOUND_PHRASE, ceNestPasBon.tokens.first().matchType)
    }

    @Test
    fun testCompoundNumberDecompositionInSentences() {
        // 25 -> vingt + cinq
        val twentyFive = SignTranslationEngine.translateSentence("25")
        assertTrue(twentyFive.isSuccessful)
        assertTrue(twentyFive.hasNumbers)
        assertEquals(listOf("vingt", "cinq"), twentyFive.tokens.map { it.signWord.word })
        assertTrue(twentyFive.tokens.all { it.matchType == MatchType.NUMBER })
        assertEquals(1, twentyFive.totalWordsCount)
        assertEquals(1, twentyFive.translatedWordsCount)

        // 75 -> soixante + quinze (French base-20/60 structure)
        val seventyFive = SignTranslationEngine.translateSentence("75")
        assertEquals(listOf("soixante", "quinze"), seventyFive.tokens.map { it.signWord.word })

        // 94 -> quatre-vingts + quatorze
        val ninetyFour = SignTranslationEngine.translateSentence("94")
        assertEquals(listOf("quatre-vingts", "quatorze"), ninetyFour.tokens.map { it.signWord.word })

        // 235 -> deux + cent + trente + cinq
        val twoThirtyFive = SignTranslationEngine.translateSentence("235")
        assertEquals(listOf("deux", "cent", "trente", "cinq"), twoThirtyFive.tokens.map { it.signWord.word })

        // Leading-zero or >= 1000 falls back to digit-by-digit signs
        val code06 = SignTranslationEngine.translateSentence("06")
        assertEquals(listOf("zéro", "six"), code06.tokens.map { it.signWord.word })

        val year2026 = SignTranslationEngine.translateSentence("2026")
        assertEquals(listOf("deux", "zéro", "deux", "six"), year2026.tokens.map { it.signWord.word })

        // Sentence mixing words and compound number
        val mixed = SignTranslationEngine.translateSentence("Bonjour merci 42")
        assertTrue(mixed.isFullCoverage)
        assertEquals(listOf("bonjour", "merci", "quarante", "deux"), mixed.tokens.map { it.signWord.word })

        // Disabled number decomposition leaves 42 unmatched when fingerspelling is also disabled
        val disabled = SignTranslationEngine.translateSentence(
            "42",
            TranslationOptions(enableFingerspellingFallback = false, enableNumberDecomposition = false)
        )
        assertFalse(disabled.isSuccessful)
        assertEquals(listOf("42"), disabled.unmatchedWords)
    }

    @Test
    fun testHyphenatedExpressionsAndKabyleQuickPhrasesPreserveMatch() {
        val whatDoing = SignTranslationEngine.translateSentence("Qu'est-ce que tu fais ?")
        assertEquals(1, whatDoing.tokens.size)
        assertEquals("qu'est-ce que tu fais", whatDoing.tokens.first().signWord.word)
        assertEquals(MatchType.COMPOUND_PHRASE, whatDoing.tokens.first().matchType)

        val howOld = SignTranslationEngine.translateSentence("Quel âge as-tu ?")
        assertEquals(1, howOld.tokens.size)
        assertEquals("quel âge as-tu", howOld.tokens.first().signWord.word)

        val whereLive = SignTranslationEngine.translateSentence("Où habites-tu ?")
        assertEquals(1, whereLive.tokens.size)
        assertEquals("où habites-tu", whereLive.tokens.first().signWord.word)

        val seventeen = SignTranslationEngine.translateSentence("dix-sept")
        assertEquals(1, seventeen.tokens.size)
        assertEquals("dix-sept", seventeen.tokens.first().signWord.word)

        // Built-in Kabyle quick phrase "Ttxil-k" must resolve to "s'il te plait" instead of fingerspelling
        val kabPlease = SignTranslationEngine.translateSentence("Ttxil-k")
        assertEquals(1, kabPlease.tokens.size)
        assertEquals("s'il te plait", kabPlease.tokens.first().signWord.word)
        assertFalse(kabPlease.hasFingerspelling)

        // Standalone hyphens between words still normalize cleanly as separators
        assertEquals("bonjour merci", SignTranslationEngine.normalize("Bonjour - merci !"))
    }

    @Test
    fun testRegularPluralFallbackAvoidsFingerspelling() {
        val result = SignTranslationEngine.translateSentence("enfants hommes maisons")
        assertTrue(result.isSuccessful)
        assertFalse(result.hasFingerspelling)
        assertEquals(listOf("enfant", "homme", "maison"), result.tokens.map { it.signWord.word })
        assertTrue(result.tokens.all { it.matchType == MatchType.SYNONYM })
    }
}
