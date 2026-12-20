package com.berbersoft.traducteursignestext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignDictionaryTest {

    @Test
    fun testFindSignByWordFrenchSalutations() {
        val bonjour = SignDictionary.findSignByWord("bonjour")
        assertNotNull(bonjour)
        assertEquals("bonjour", bonjour?.word)
        assertEquals(SignCategory.BASIC, bonjour?.category)

        val salut = SignDictionary.findSignByWord("salut")
        assertNotNull(salut)
        assertEquals("bonjour", salut?.word)

        val auRevoir = SignDictionary.findSignByWord("au revoir")
        assertNotNull(auRevoir)
        assertEquals("au revoir", auRevoir?.word)
    }

    @Test
    fun testFindSignByWordEnglishAndArabic() {
        // English synonyms
        val hello = SignDictionary.findSignByWord("hello")
        assertNotNull(hello)
        assertEquals("bonjour", hello?.word)

        val thanks = SignDictionary.findSignByWord("thank you")
        assertNotNull(thanks)
        assertEquals("merci", thanks?.word)

        // Arabic synonyms
        val marhaban = SignDictionary.findSignByWord("مرحبا")
        assertNotNull(marhaban)
        assertEquals("bonjour", marhaban?.word)

        val shukran = SignDictionary.findSignByWord("شكرا")
        assertNotNull(shukran)
        assertEquals("merci", shukran?.word)
    }

    @Test
    fun testFindSignByWordCaseAndWhitespaceInsensitive() {
        val mixedCase = SignDictionary.findSignByWord("  bOnJoUr  ")
        assertNotNull(mixedCase)
        assertEquals("bonjour", mixedCase?.word)

        val upperMerci = SignDictionary.findSignByWord("MERCI")
        assertNotNull(upperMerci)
        assertEquals("merci", upperMerci?.word)
    }

    @Test
    fun testFindSignByWordUnknownWordReturnsNull() {
        val unknown = SignDictionary.findSignByWord("mot_inconnu_xyz_123")
        assertNull(unknown)
    }

    @Test
    fun testGetWordsByCategory() {
        val days = SignDictionary.getWordsByCategory(SignCategory.DAYS)
        assertEquals(7, days.size)
        assertTrue(days.all { it.category == SignCategory.DAYS })

        val alphabet = SignDictionary.getWordsByCategory(SignCategory.ALPHABET)
        assertEquals(26, alphabet.size)
        assertTrue(alphabet.all { it.category == SignCategory.ALPHABET })

        val basic = SignDictionary.getWordsByCategory(SignCategory.BASIC)
        assertTrue(basic.isNotEmpty())
        assertTrue(basic.any { it.word == "bonjour" })
    }

    @Test
    fun testHasVideoAndGetVideoFileName() {
        // Alphabet
        assertTrue(SignDictionary.hasVideo("lettre a"))
        assertEquals("a", SignDictionary.getVideoFileName("lettre a"))
        assertEquals("z", SignDictionary.getVideoFileName("lettre z"))

        // Common actions and expressions
        assertTrue(SignDictionary.hasVideo("apprendre"))
        assertEquals("apprendre", SignDictionary.getVideoFileName("apprendre"))

        assertTrue(SignDictionary.hasVideo("c'est bon"))
        assertEquals("cestbon", SignDictionary.getVideoFileName("c'est bon"))

        // Verify corrected mappings
        assertEquals("tupeuxsignerlentement", SignDictionary.getVideoFileName("tu peux signer lentement"))
        assertEquals("tumaccomapgnes", SignDictionary.getVideoFileName("tu m'accompagnes"))

        // Non-video words
        assertFalse(SignDictionary.hasVideo("bonjour"))
        assertFalse(SignDictionary.hasVideo("lundi"))

        // Safe fallback for unmapped words does not throw exception
        val fallback = SignDictionary.getVideoFileName("nonexistent word")
        assertEquals("nonexistentword", fallback)
    }

    @Test
    fun testFullAlphabetAndNumericAliasesAndDiacriticFallback() {
        // Single-letter lookups for full alphabet a..z
        for (ch in 'a'..'z') {
            val single = SignDictionary.findSignByWord(ch.toString())
            assertNotNull("Expected sign for letter '$ch'", single)
            assertEquals("lettre $ch", single?.word)

            val english = SignDictionary.findSignByWord("letter $ch")
            assertEquals("lettre $ch", english?.word)
        }

        // Extended numeric aliases (11..100)
        assertEquals("onze", SignDictionary.findSignByWord("11")?.word)
        assertEquals("quinze", SignDictionary.findSignByWord("15")?.word)
        assertEquals("vingt", SignDictionary.findSignByWord("20")?.word)
        assertEquals("soixante-dix", SignDictionary.findSignByWord("70")?.word)
        assertEquals("cent", SignDictionary.findSignByWord("100")?.word)

        // Diacritic-insensitive fallback
        assertEquals("ça va", SignDictionary.findSignByWord("ca va")?.word)
        assertEquals("désolé", SignDictionary.findSignByWord("desole")?.word)
        assertEquals("école", SignDictionary.findSignByWord("ecole")?.word)
        assertEquals("s'il te plait", SignDictionary.findSignByWord("s'il te plaît")?.word)

        // French conjunction "ou" should not falsely resolve to "où"
        assertNull(SignDictionary.findSignByWord("ou"))
        assertEquals("où", SignDictionary.findSignByWord("où")?.word)
    }

    @Test
    fun testShadowedPhraseAndNewlyMappedVideoSign() {
        // "ce n'est pas bon" must resolve to its own entry rather than "pas bon"
        val ceNestPasBon = SignDictionary.findSignByWord("ce n'est pas bon")
        assertNotNull(ceNestPasBon)
        assertEquals("ce n'est pas bon", ceNestPasBon?.word)
        assertTrue(SignDictionary.hasVideo("ce n'est pas bon"))
        assertEquals("cenestpasbon", SignDictionary.getVideoFileName("ce n'est pas bon"))

        // "ça ne fait rien" maps to existing raw resource canefaitrien.mp4
        val caNeFaitRien = SignDictionary.findSignByWord("ça ne fait rien")
        assertNotNull(caNeFaitRien)
        assertEquals("ça ne fait rien", caNeFaitRien?.word)
        assertTrue(SignDictionary.hasVideo("ça ne fait rien"))
        assertEquals("canefaitrien", SignDictionary.getVideoFileName("ça ne fait rien"))
        assertEquals("ça ne fait rien", SignDictionary.findSignByWord("never mind")?.word)
    }

    @Test
    fun testCategoryDeduplicationAndSearchSigns() {
        val questions = SignDictionary.getWordsByCategory(SignCategory.QUESTIONS)
        val distinctWords = questions.map { it.word }.distinct()
        assertEquals(distinctWords.size, questions.size)

        // Diacritic-insensitive search
        val accentSearch = SignDictionary.searchSigns(query = "ecole")
        assertTrue(accentSearch.any { it.word == "école" })

        // Synonym-aware search ("hello" finds "bonjour")
        val synonymSearch = SignDictionary.searchSigns(query = "hello")
        assertEquals("bonjour", synonymSearch.firstOrNull()?.word)

        // Category + videoOnly filtering
        val videoQuestions = SignDictionary.searchSigns(
            category = SignCategory.QUESTIONS,
            videoOnly = true
        )
        assertTrue(videoQuestions.isNotEmpty())
        assertTrue(videoQuestions.all { it.category == SignCategory.QUESTIONS && SignDictionary.hasVideo(it.word) })

        // allowedWords filtering (used for favorites)
        val filtered = SignDictionary.searchSigns(allowedWords = setOf("bonjour", "merci"))
        assertEquals(listOf("bonjour", "merci"), filtered.map { it.word })
    }

    @Test
    fun testUnshadowedVideoPhraseAndNewlyWiredEntries() {
        // "je suis désolé" must resolve to its video entry instead of being shadowed by "désolé"
        val sorryPhrase = SignDictionary.findSignByWord("je suis désolé")
        assertNotNull(sorryPhrase)
        assertEquals("je suis désolé", sorryPhrase?.word)
        assertTrue(SignDictionary.hasVideo("je suis désolé"))
        assertEquals("jesuisdesole", SignDictionary.getVideoFileName("je suis désolé"))

        // Existing drawable assets and declared synonym targets
        assertEquals("trente", SignDictionary.findSignByWord("30")?.word)
        assertEquals("trente", SignDictionary.findSignByWord("thirty")?.word)
        assertEquals("quel âge as-tu", SignDictionary.findSignByWord("how old are you")?.word)
        assertEquals("où habites-tu", SignDictionary.findSignByWord("where do you live")?.word)
        assertEquals("enchanté", SignDictionary.findSignByWord("nice to meet you")?.word)
        assertEquals("pharmacie", SignDictionary.findSignByWord("pharmacy")?.word)
        assertEquals("restaurant", SignDictionary.findSignByWord("restaurant")?.word)
        assertEquals("taxi", SignDictionary.findSignByWord("cab")?.word)
        assertEquals("téléphone", SignDictionary.findSignByWord("phone")?.word)

        // Kabyle greetings and politeness synonyms
        assertEquals("bonjour", SignDictionary.findSignByWord("azul")?.word)
        assertEquals("merci", SignDictionary.findSignByWord("tanemmirt")?.word)
        assertEquals("au revoir", SignDictionary.findSignByWord("ar tufat")?.word)
        assertEquals("s'il te plait", SignDictionary.findSignByWord("ttxil-k")?.word)
        assertEquals("ça va", SignDictionary.findSignByWord("amek tettiliḍ")?.word)
        assertEquals("je n'ai pas compris", SignDictionary.findSignByWord("ur fhimeɣ ara")?.word)
    }
}
