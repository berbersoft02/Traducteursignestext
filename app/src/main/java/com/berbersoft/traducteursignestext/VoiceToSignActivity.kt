package com.berbersoft.traducteursignestext

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.berbersoft.traducteursignestext.ui.theme.DreamyBackground
import com.berbersoft.traducteursignestext.ui.theme.TraducteursignestextTheme
import com.berbersoft.traducteursignestext.utils.ThemeHelper
import kotlinx.coroutines.delay
import kotlin.random.Random

class VoiceToSignActivity : ComponentActivity() {
    private var speechRecognizer: SpeechRecognizer? = null
    private lateinit var controller: VoiceToSignController
    private var uiState by mutableStateOf(VoiceToSignUiState())

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startListening()
        } else {
            syncState { controller.setListening(false) }
            Toast.makeText(
                this,
                localizedText(
                    uiState.selectedLanguage,
                    fr = "Permission micro refusée",
                    en = "Microphone permission denied",
                    ar = "تم رفض إذن الميكروفون",
                    kab = "Tasiregt n umikru tugi"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appLanguage = intent?.getStringExtra("language") ?: "fr"
        controller = VoiceToSignController(initialLanguage = appLanguage)

        val speechAvailable = SpeechRecognizer.isRecognitionAvailable(this)
        controller.setSpeechAvailable(speechAvailable)

        // Traiter l'intent s'il provient de Google Assistant
        intent?.data?.let { uri ->
            if (uri.toString().contains("/translate")) {
                uri.getQueryParameter("query")?.let { text ->
                    controller.translateInput(text, autoPlay = true)
                }
            }
        }

        if (speechAvailable) {
            setupSpeechRecognizer()
        }

        uiState = controller.uiState

        setContent {
            TraducteursignestextTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val state = uiState

                    LaunchedEffect(
                        state.playerState.isPlaying,
                        state.playerState.currentIndex,
                        state.translationResult
                    ) {
                        if (state.playerState.isPlaying && state.hasSequence) {
                            delay(controller.getCurrentTokenDurationMs())
                            syncState { controller.onAutoAdvanceTick() }
                        }
                    }

                    VoiceToSignScreen(
                        uiState = state,
                        onBack = { finish() },
                        onLanguageSelected = { lang ->
                            syncState { controller.setLanguage(lang) }
                        },
                        onInputTextChanged = { text ->
                            syncState { controller.updateInputText(text) }
                        },
                        onTranslateText = { text ->
                            syncState { controller.translateInput(text, autoPlay = true) }
                        },
                        onStartListening = {
                            if (!state.isSpeechAvailable) {
                                Toast.makeText(
                                    this,
                                    localizedText(
                                        state.selectedLanguage,
                                        fr = "Reconnaissance vocale indisponible, utilisez la saisie texte",
                                        en = "Voice recognition unavailable, please type your text",
                                        ar = "التعرف الصوتي غير متوفر، يرجى كتابة النص",
                                        kab = "Aɛqal n taɣect ulac-it, aru aḍris"
                                    ),
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                syncState { controller.setListening(true) }
                                checkPermissionAndStartListening()
                            }
                        },
                        onStopListening = {
                            syncState { controller.setListening(false) }
                            speechRecognizer?.stopListening()
                        },
                        onPlayPause = { syncState { controller.togglePlayPause() } },
                        onNext = { syncState { controller.next() } },
                        onPrevious = { syncState { controller.previous() } },
                        onSeekTo = { index -> syncState { controller.seekTo(index) } },
                        onToggleLoop = { syncState { controller.toggleLoop() } },
                        onCycleSpeed = { syncState { controller.cycleSpeed() } },
                        onRestart = {
                            syncState {
                                controller.restart()
                                controller.play()
                            }
                        },
                        onReset = { syncState { controller.reset() } }
                    )
                }
            }
        }
    }

    private fun setupSpeechRecognizer() {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val recognized = matches?.firstOrNull()
                    if (recognized != null) {
                        Log.d("VoiceRecognition", "Texte reconnu (${uiState.selectedLanguage}): '$recognized'")
                        val translation = syncState { controller.translateInput(recognized, autoPlay = true) }
                        if (translation != null && translation.isSuccessful) {
                            Toast.makeText(
                                this@VoiceToSignActivity,
                                "${translation.tokens.size} signe(s) — ${translation.tokens.first().signWord.word}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        syncState { controller.setListening(false) }
                    }
                }

                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onError(error: Int) {
                    syncState {
                        controller.setListening(false)
                        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            controller.setError(
                                localizedText(
                                    uiState.selectedLanguage,
                                    fr = "Aucune parole détectée, réessayez ou tapez votre phrase",
                                    en = "No speech detected, try again or type your phrase",
                                    ar = "لم يتم اكتشاف كلام، حاول مرة أخرى أو اكتب عبارتك",
                                    kab = "Ulac awal i d-yettwaɛqlen, ɛreḍ tikkelt-nniḍen neɣ aru"
                                )
                            )
                        }
                    }
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private inline fun <T> syncState(block: () -> T): T {
        val result = block()
        uiState = controller.uiState
        return result
    }

    private fun checkPermissionAndStartListening() {
        when {
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> {
                startListening()
            }
            else -> {
                requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun startListening() {
        val recognizer = speechRecognizer ?: run {
            syncState { controller.setListening(false) }
            return
        }
        val intentLocale = when (uiState.selectedLanguage) {
            "ar" -> "ar-SA"
            "en" -> "en-US"
            else -> "fr-FR"
        }

        val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, intentLocale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, intentLocale)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, intentLocale)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Parlez maintenant...")
        }
        try {
            syncState { controller.setListening(true) }
            recognizer.startListening(recognizerIntent)
        } catch (e: Exception) {
            syncState { controller.setListening(false) }
            Log.e("VoiceRecognition", "Failed to start speech recognizer", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
}

private fun localizedText(
    language: String,
    fr: String,
    en: String,
    ar: String,
    kab: String = fr
): String = when (language) {
    "en" -> en
    "ar" -> ar
    "kab" -> kab
    else -> fr
}

@Composable
fun VoiceToSignScreen(
    uiState: VoiceToSignUiState,
    onBack: () -> Unit = {},
    onLanguageSelected: (String) -> Unit,
    onInputTextChanged: (String) -> Unit = {},
    onTranslateText: (String) -> Unit = {},
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onSeekTo: (Int) -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onCycleSpeed: () -> Unit = {},
    onRestart: () -> Unit = {},
    onReset: () -> Unit
) {
    val context = LocalContext.current
    val currentTheme = ThemeHelper.getTheme(context)
    val keyboardController = LocalSoftwareKeyboardController.current
    val currentToken = uiState.currentToken
    val tokens = uiState.translationResult?.tokens.orEmpty()
    val playerState = uiState.playerState

    Box(modifier = Modifier.fillMaxSize()) {
        DreamyBackground(theme = currentTheme)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // En-tête + sélecteur de langue vocale
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .background(Color.White.copy(alpha = 0.1f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = Color.White
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LanguageChip("FR", "fr", uiState.selectedLanguage, onLanguageSelected)
                    LanguageChip("EN", "en", uiState.selectedLanguage, onLanguageSelected)
                    LanguageChip("AR", "ar", uiState.selectedLanguage, onLanguageSelected)
                }

                Spacer(modifier = Modifier.size(40.dp))
            }

            // Champ de saisie texte pour traduire une phrase sans micro
            OutlinedTextField(
                value = uiState.inputText,
                onValueChange = onInputTextChanged,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        text = localizedText(
                            uiState.selectedLanguage,
                            fr = "Tapez un mot ou une phrase (ex: Bonjour merci)...",
                            en = "Type a word or sentence (e.g. Hello thank you)...",
                            ar = "اكتب كلمة أو جملة للترجمة...",
                            kab = "Aru awal neɣ tafyirt..."
                        ),
                        color = Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onTranslateText(uiState.inputText)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Traduire",
                            tint = Color(0xFF64B5F6)
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        keyboardController?.hide()
                        onTranslateText(uiState.inputText)
                    }
                ),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF64B5F6),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                    cursorColor = Color(0xFF64B5F6)
                )
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Zone principale avec effet de profondeur
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF1A237E).copy(alpha = 0.2f))
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (currentToken != null) {
                    val currentWord = currentToken.signWord
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Progression et résumé de la séquence
                        if (tokens.size > 1) {
                            val progress = (playerState.currentIndex + 1).toFloat() / tokens.size.toFloat()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${playerState.currentIndex + 1} / ${tokens.size}",
                                    color = Color(0xFF90CAF9),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = matchTypeLabel(currentToken.matchType, uiState.selectedLanguage),
                                    color = if (currentToken.isFingerspelled) Color(0xFFFFD54F) else Color(0xFF80CBC4),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = Color(0xFF64B5F6),
                                trackColor = Color.White.copy(alpha = 0.15f)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        // Lecteur vidéo ou image du signe courant
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.3f))
                                .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (SignDictionary.isVideoWord(currentWord.word)) {
                                VideoPlayer(currentWord)
                            } else {
                                Image(
                                    painter = painterResource(id = currentWord.imageRes),
                                    contentDescription = currentWord.description,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = currentWord.word.uppercase(),
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = currentWord.description,
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Puces de séquence cliquables + contrôles de lecture
                        if (tokens.size > 1) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                itemsIndexed(tokens) { index, token ->
                                    val isCurrent = index == playerState.currentIndex
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                when {
                                                    isCurrent -> Color(0xFF2196F3)
                                                    token.isFingerspelled -> Color(0xFFFFB300).copy(alpha = 0.22f)
                                                    else -> Color.White.copy(alpha = 0.12f)
                                                }
                                            )
                                            .border(
                                                1.dp,
                                                if (isCurrent) Color(0xFF90CAF9) else Color.White.copy(alpha = 0.2f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .clickable { onSeekTo(index) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = if (token.isFingerspelled) {
                                                token.sourceText.uppercase()
                                            } else {
                                                token.signWord.word
                                            },
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            SequencePlaybackBar(
                                playerState = playerState,
                                onPrevious = onPrevious,
                                onPlayPause = onPlayPause,
                                onNext = onNext,
                                onToggleLoop = onToggleLoop,
                                onCycleSpeed = onCycleSpeed
                            )
                        }
                    }
                } else {
                    LiveWaveform(
                        isListening = uiState.isListening,
                        isSpeechAvailable = uiState.isSpeechAvailable,
                        language = uiState.selectedLanguage
                    )
                }
            }

            if (uiState.errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = uiState.errorMessage,
                    color = Color(0xFFFFCC80),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFF9800).copy(alpha = 0.18f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            // Barre d'actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FloatingActionButton(
                    onClick = onReset,
                    containerColor = Color(0xFF455A64),
                    contentColor = Color.White,
                    modifier = Modifier
                        .size(56.dp)
                        .shadow(8.dp, CircleShape)
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reset")
                }

                ListeningButton(
                    isListening = uiState.isListening,
                    onStartListening = onStartListening,
                    onStopListening = onStopListening
                )

                if (uiState.hasSequence) {
                    FloatingActionButton(
                        onClick = onRestart,
                        containerColor = Color(0xFF1E88E5),
                        contentColor = Color.White,
                        modifier = Modifier
                            .size(56.dp)
                            .shadow(8.dp, CircleShape)
                    ) {
                        Icon(imageVector = Icons.Default.Replay, contentDescription = "Rejouer")
                    }
                } else {
                    Spacer(modifier = Modifier.size(56.dp))
                }
            }
        }
    }
}

private fun matchTypeLabel(matchType: MatchType, language: String): String = when (matchType) {
    MatchType.EXACT -> localizedText(language, "Correspondance exacte", "Exact match", "مطابقة تامة")
    MatchType.SYNONYM -> localizedText(language, "Synonyme", "Synonym", "مرادف")
    MatchType.COMPOUND_PHRASE -> localizedText(language, "Expression", "Phrase", "عبارة")
    MatchType.FINGERSPELLED -> localizedText(language, "Dactylologie (A-Z)", "Fingerspelling (A-Z)", "تهجئة بالأصابع")
}

@Composable
fun SequencePlaybackBar(
    playerState: PlayerState,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleLoop: () -> Unit,
    onCycleSpeed: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.25f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleLoop) {
            Icon(
                imageVector = Icons.Default.Repeat,
                contentDescription = "Boucle",
                tint = if (playerState.isLooping) Color(0xFF64B5F6) else Color.White.copy(alpha = 0.5f)
            )
        }

        IconButton(onClick = onPrevious) {
            Icon(
                imageVector = Icons.Default.SkipPrevious,
                contentDescription = "Précédent",
                tint = Color.White
            )
        }

        IconButton(
            onClick = onPlayPause,
            modifier = Modifier
                .size(40.dp)
                .background(Color(0xFF2196F3), CircleShape)
        ) {
            Icon(
                imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (playerState.isPlaying) "Pause" else "Lecture",
                tint = Color.White
            )
        }

        IconButton(onClick = onNext) {
            Icon(
                imageVector = Icons.Default.SkipNext,
                contentDescription = "Suivant",
                tint = Color.White
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .clickable { onCycleSpeed() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = "${playerState.speed}x",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun LanguageChip(
    text: String,
    code: String,
    selectedCode: String,
    onSelect: (String) -> Unit
) {
    val isSelected = code == selectedCode
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (isSelected) Color(0xFF2196F3) else Color.White.copy(alpha = 0.1f)
            )
            .border(
                1.dp,
                if (isSelected) Color(0xFF64B5F6) else Color.White.copy(alpha = 0.2f),
                RoundedCornerShape(20.dp)
            )
            .clickable { onSelect(code) }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            fontSize = 14.sp
        )
    }
}

@Composable
fun ListeningButton(
    isListening: Boolean,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit
) {
    val buttonAnim = rememberInfiniteTransition(label = "buttonPulse")
    val scale by buttonAnim.animateFloat(
        initialValue = if (isListening) 0.95f else 1f,
        targetValue = if (isListening) 1.05f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "buttonScale"
    )

    FloatingActionButton(
        onClick = if (isListening) onStopListening else onStartListening,
        containerColor = if (isListening) Color(0xFFE53935) else Color(0xFF4CAF50),
        contentColor = Color.White,
        modifier = Modifier
            .size(72.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isListening) 16.dp else 8.dp,
                shape = CircleShape,
                ambientColor = if (isListening) Color(0xFFE53935) else Color(0xFF4CAF50)
            )
    ) {
        Icon(
            imageVector = if (isListening) Icons.Default.MicNone else Icons.Default.Mic,
            contentDescription = if (isListening) "Arrêter l'écoute" else "Commencer l'écoute",
            modifier = Modifier.size(36.dp)
        )
    }
}

@Composable
fun VoiceToSignContent(
    currentWord: SignWord?,
    isListening: Boolean,
    selectedLanguage: String = "fr",
    onLanguageSelected: (String) -> Unit = {},
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onReset: () -> Unit
) {
    val result = currentWord?.let {
        TranslationResult(
            originalText = it.word,
            normalizedText = it.word,
            tokens = listOf(SignToken(sourceText = it.word, signWord = it)),
            unmatchedWords = emptyList(),
            totalWordsCount = 1,
            translatedWordsCount = 1
        )
    }
    VoiceToSignScreen(
        uiState = VoiceToSignUiState(
            selectedLanguage = selectedLanguage,
            isListening = isListening,
            translationResult = result,
            currentToken = result?.tokens?.firstOrNull(),
            totalTokens = result?.tokens?.size ?: 0
        ),
        onLanguageSelected = onLanguageSelected,
        onStartListening = onStartListening,
        onStopListening = onStopListening,
        onReset = onReset
    )
}

@Composable
fun VideoPlayer(signWord: SignWord) {
    val context = LocalContext.current
    val videoFileName = SignDictionary.getVideoFileName(signWord.word)
    val videoUri = Uri.parse("android.resource://${context.packageName}/raw/$videoFileName")

    key(signWord.word) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setOnErrorListener { _, _, _ -> true }
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        start()
                    }
                    tag = videoUri.toString()
                    setVideoURI(videoUri)
                }
            },
            update = { view ->
                val uriString = videoUri.toString()
                if (view.tag != uriString) {
                    view.tag = uriString
                    view.setVideoURI(videoUri)
                    view.start()
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun LiveWaveform(
    isListening: Boolean,
    isSpeechAvailable: Boolean = true,
    language: String = "fr"
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform")

    val color by infiniteTransition.animateColor(
        initialValue = Color(0xFF4CAF50),
        targetValue = if (isListening) Color(0xFFFF5252) else Color(0xFF4CAF50),
        animationSpec = infiniteRepeatable(
            animation = tween(2000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "color"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isListening) {
                for (i in 0..2) {
                    val scale by infiniteTransition.animateFloat(
                        initialValue = 1f,
                        targetValue = 2.5f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(2000, delayMillis = i * 500, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "ripple$i"
                    )
                    val alpha by infiniteTransition.animateFloat(
                        initialValue = 0.5f,
                        targetValue = 0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(2000, delayMillis = i * 500, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "alpha$i"
                    )

                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .scale(scale)
                            .border(2.dp, color.copy(alpha = alpha), CircleShape)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(60.dp)
            ) {
                repeat(5) { index ->
                    val height by infiniteTransition.animateFloat(
                        initialValue = 10f,
                        targetValue = if (isListening) Random.nextFloat() * 50f + 20f else 10f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(
                                durationMillis = 300 + index * 100,
                                easing = FastOutSlowInEasing
                            ),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "bar$index"
                    )

                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(height.dp)
                            .background(color, RoundedCornerShape(3.dp))
                    )
                }
            }

            Icon(
                imageVector = if (isListening) Icons.Default.Mic else Icons.Default.MicNone,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(24.dp)
                    .offset(y = 40.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = when {
                isListening -> localizedText(
                    language,
                    fr = "Je vous écoute...",
                    en = "Listening...",
                    ar = "أستمع إليك...",
                    kab = "La k-ssell-aɣ..."
                )
                !isSpeechAvailable -> localizedText(
                    language,
                    fr = "Micro indisponible — saisissez votre phrase ci-dessus",
                    en = "Speech unavailable — type your phrase above",
                    ar = "الميكروفون غير متاح — اكتب عبارتك أعلاه"
                )
                else -> localizedText(
                    language,
                    fr = "Parlez ou tapez une phrase pour voir les signes",
                    en = "Speak or type a phrase to see the signs",
                    ar = "تحدث أو اكتب عبارة لعرض الإشارات"
                )
            },
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}
