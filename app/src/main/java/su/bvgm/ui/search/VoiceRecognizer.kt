package su.bvgm.ui.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import su.bvgm.R
import kotlin.math.sqrt

// RecognitionService.ERROR_LANGUAGE_PACK_ERROR (13) is not exposed by SpeechRecognizer
private const val ERROR_LANGUAGE_PACK = 13
const val MAX_VOLUME_SAMPLES = 64
private const val METER_SAMPLE_RATE = 16000

// Shortcut: hardcoded bias terms for speech recognizer; extend when the dictionary grows.
internal fun pickBestHypothesis(candidates: List<String>, terms: List<String> = SANSKRIT_BIAS_TERMS): String {
    val top = candidates.take(3).map { it.trim() }.filter { it.isNotEmpty() }
    if (top.isEmpty()) return candidates.firstOrNull()?.trim().orEmpty()
    val termWords = terms.flatMap { it.lowercase().split(Regex("[\\s-]+")) }
        .filter { it.length >= 3 }
        .toSet()
    val best = top.firstOrNull { hypothesis ->
        val words = hypothesis.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        words.any { it in termWords }
    }
    return best ?: top.first()
}

internal fun buildBiasingStrings(terms: List<String> = SANSKRIT_BIAS_TERMS): ArrayList<String> {
    val out = linkedSetOf<String>()
    for (term in terms) {
        val t = term.trim()
        if (t.isEmpty()) continue
        out.add(t)
        if (t.contains('-')) out.add(t.replace('-', ' '))
    }
    return ArrayList(out)
}

internal val SANSKRIT_BIAS_TERMS = arrayListOf(
    "Шримад Бхагаватам", "Бхагавад гита",
    "Шри Чайтанья", "Чайтанья Чаритамрита", "Махабхарата", "Рамаяна",
    "кришна", "рама", "харе кришна", "маха мантра",
    "прабхупада", "Шрила Прабхупада", "Бхактиведанта",
    "Вриндаван", "Майяпур", "Враджа",
    "бхакти", "бхаджана", "киртана", "джапа", "харинама",
    "гуру", "садху", "санга", "сева", "пуджа", "прасада",
    "шлока", "пурана", "веды", "упанишады",
    // имена
    "арджуна", "санджая", "дхритараштра", "дурьйодхана", "юдхиштхира", "бхима", "бхишма",
    "дрона", "дроначарья", "карна", "ашваттхама", "кунти", "гандхари", "панду", "пандава",
    "сахадева", "юдхаманью", "ююдхана", "джаядратха", "абхиманью", "вирата", "субхадра",
    "амбариши", "вишвамитра", "саумадатти", "сомадатта", "кунтибходжа", "кашираджа",
    "читраратха", "пуруджит", "бхуришрава", "савьясачи", "уттамауджа", "икшваку", "галава",
    "мудгала", "ягьявалкья", "парашара", "дакша", "деваки", "яшода", "девахути", "васудева",
    "праджапати", "патанджали", "чайтанья", "нитьянанда", "пракашананда", "рамануджа",
    "вишванатха", "кулашекхара", "видьябхушана", "бхактисиддханта", "нарада", "вьяса",
    "вьясадева", "шукадева", "хираньякашипу", "хираньягарбха", "нрисимха", "прабху",
    // божества, миры, существа
    "вишну", "нараяна", "хришикеша", "мадхава", "мадхусудана", "говинда", "гопала", "кесава",
    "ачьюта", "ананта", "баладева", "баларама", "джаганнатх", "пурушоттама", "бхагаван",
    "брахман", "брахма", "параматма", "парамешвара", "адхокшаджа", "йогешвара",
    "гарбходакашайи", "кширодакашайи", "мадхавендра", "говардхана", "матхура", "митхила",
    "курукшетра", "куру", "индра", "агни", "варуна", "ваю", "чандра", "сурья", "сома",
    "вайкунтха", "брахмалока", "индралока", "сатьялока", "сурьялока", "чандралока",
    "кришналока", "вираджа", "дева", "якша", "гандхарва", "сиддха", "ракшаса", "пишача",
    "лакшми", "сарасвати",
    // философия и практика
    "йога", "йог", "йогин", "бхакта", "джнана", "аджнана", "джнани", "видья",
    "авидья", "карма", "гуна", "ниргуна", "майа", "майя", "майавада", "пракрити", "прадхана",
    "пуруша", "пурушартха", "атма", "джива", "дживатма", "деха", "дехи", "буддхи", "аханкара",
    "дамбха", "кама", "кродха", "лобха", "моха", "мада", "матсарья", "читта", "ананда",
    "сукха", "духкха", "шанти", "раса", "лила", "према", "шакти", "вибхути", "сварупа",
    "таттва", "санатана", "дхарма", "адхарма", "мокша", "мукти", "нирвана", "самадхи",
    "дхьяна", "тапас", "тапасья", "ягья", "яджна", "экадаши", "санкиртана",
    "шравана", "прасад", "пранава", "пранаяма", "асана", "кумбхака", "чакра", "хатха",
    "ану", "парампара", "махатма", "махараджа", "свами", "ачарья", "госвами",
    "шри", "шрила", "шрипада", "мантра", "ом", "веда", "веданта", "упанишад", "шастра",
    "шрути", "самхита", "варна", "варнашрама", "ашрам", "брахмачари", "грихастха",
    "ванапрастха", "санньяса", "санньяси", "кшатрий", "шудра", "кшетра", "кшетрагья",
    "акшара", "кшара", "садхана", "садхака", "сиддхи", "самбандха",
    "прайашчитта", "пратиштха", "ништха", "нишкама", "чинмайа", "саумья", "амала",
    "атмарама", "джигьясу", "анади", "атхарва", "яджур", "санкхья", "джагат", "джанма",
    "джанардана", "двиджа", "гхора", "врикша", "ашваттха", "бхута", "бхава", "стхита",
    "стхира", "теджас", "кшама", "кшанти", "кшайа", "дхира", "дхрува", "дхама", "джьоти",
    "джйоти", "брахмаджьоти", "мукха", "питха", "пантха", "праджа", "пунджa", "пхала",
    "пхалгу", "нидхана", "никхила", "мукхья", "мадхья", "магха", "бхога", "бхуми", "бхашья",
    "бхарата", "биджа", "бхайа", "абхая", "артха", "авастха", "джвара", "гудха",
    "абхидея", "прайоджана",
    // глагольные формы из санскритских цитат
    "джайате", "праджайате", "бхаджате", "бхунджате", "йуджйате", "катхйате", "лабхате",
    "адхийате", "враджати", "бхрамати", "бхавати", "тиштхати", "канкшати", "камайата",
    "камайе", "иччхами", "сриджами", "арадхйате",
    // частицы и короткие слова из цитат
    "эва", "эвам", "эка", "экам", "эша", "этад", "этат", "этавад", "энам", "эвасадху",
    "сакшад", "татха", "атха", "адхо",
    // Ачарьи
    "Рамануджачарья", "Мадхвачарья", "Вишнусвами", "Нимбаркачарья",
    "Валлабхачарья", "Чайтанья Махапрабху", "Нитьянанда Прабху",
    "Адвайта Ачарья", "Рупа Госвами", "Санатана Госвами",
    "Джива Госвами", "Рагхунатха дас Госвами", "Гопала Бхатта Госвами",
    "Рагхунатха Бхатта Госвами", "Кришнадас Кавираджа Госвами",
    "Нароттама дас Тхакур", "Вишванатха Чакраварти Тхакур",
    "Баладева Видьябхушана", "Бхактивинода Тхакур",
    "Бхактисиддханта Сарасвати", "Бхактиведанта Свами Прабхупада",
    // Праздники
    "Гаура-пурнима", "Рама-навами", "Акшая-трития", "Чандана-ятра", "Нрисимха-чатурдаши",
    "Снана-ятра", "Ратха-ятра", "Гуру-пурнима", "Баларама-пурнима", "Джанмаштами", "Нандотсава",
    "Радхаштами", "Дипавали", "Говардхана-пуджа", "Гита-джаянти", "Васанта-панчами",
    "Нитьянанда-трайодаши", "Пушья-абхишека", "Ганга-сагара-мела", "Экадаши"
)

class VoiceRecognizer(
    private val context: Context,
    private val onResult: (String) -> Unit
) {
    var listening by mutableStateOf(false)
        private set
    var recognizing by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var errorRes by mutableStateOf<Int?>(null)
        private set
    var volumeSamples by mutableStateOf<List<Float>>(emptyList())
        private set
    var currentLevel by mutableStateOf(0f)
        private set
    var heardText by mutableStateOf("")
        private set
    var submitting by mutableStateOf(false)
        private set

    val isActive get() = listening || recognizing || submitting || paused

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var audioRecord: AudioRecord? = null
    private var meterThread: Thread? = null
    @Volatile private var meterRunning = false
    @Volatile private var stoppedByUser = false
    private var pendingResult: Runnable? = null
    private var meterPeak = 0.005f
    private var rmsMin = Float.MAX_VALUE
    private var rmsMax = Float.MIN_VALUE
    private var rmsUpdates = 0
    private var meterTried = false
    private var prefixText = ""

    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun clearError() {
        errorRes = null
    }

    fun onPermissionDenied() {
        errorRes = R.string.voice_permission_denied
    }

    fun stop() {
        stoppedByUser = true
        cancelPendingResult()
        stopMeter()
        recognizer?.cancel()
        listening = false
        recognizing = false
        submitting = false
        paused = false
        heardText = ""
        prefixText = ""
        currentLevel = 0f
    }

    fun pause() {
        if (!listening && !recognizing) return
        stoppedByUser = true
        cancelPendingResult()
        stopMeter()
        recognizer?.cancel()
        if (heardText.isNotBlank()) prefixText = heardText
        listening = false
        recognizing = false
        submitting = false
        paused = true
        errorRes = null
        currentLevel = 0f
    }

    fun resume() {
        if (!paused) return
        paused = false
        startInternal(preferOffline = true, continueSession = true)
    }

    fun destroy() {
        cancelPendingResult()
        stopMeter()
        recognizer?.destroy()
        recognizer = null
    }

    private fun cancelPendingResult() {
        pendingResult?.let { mainHandler.removeCallbacks(it) }
        pendingResult = null
    }

    private fun submitResult(text: String) {
        val normalized = VaishnavaTextNormalizer.normalize(text)
        heardText = normalized
        submitting = true
        val action = Runnable {
            pendingResult = null
            submitting = false
            onResult(normalized)
        }
        pendingResult = action
        mainHandler.postDelayed(action, 800)
    }

    fun start(preferOffline: Boolean = true) {
        startInternal(preferOffline = preferOffline, continueSession = false)
    }

    private fun startInternal(preferOffline: Boolean, continueSession: Boolean) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            errorRes = R.string.voice_unavailable
            return
        }
        cancelPendingResult()
        stopMeter()
        stoppedByUser = false
        errorRes = null
        recognizing = false
        submitting = false
        paused = false
        if (!continueSession) {
            heardText = ""
            prefixText = ""
        }
        volumeSamples = emptyList()
        currentLevel = 0f
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            recognizer = it
        } ?: run {
            errorRes = R.string.voice_unavailable
            return
        }
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                stopMeter()
                listening = false
                recognizing = false
                if (stoppedByUser) return
                val candidates = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val picked = pickBestHypothesis(candidates)
                val merged = listOf(prefixText, picked).filter { it.isNotBlank() }.joinToString(" ").trim()
                if (merged.isEmpty()) {
                    errorRes = R.string.voice_no_match
                    return
                }
                submitResult(merged)
            }
            override fun onError(errorCode: Int) {
                stopMeter()
                listening = false
                recognizing = false
                submitting = false
                if (stoppedByUser) return
                if (preferOffline && errorCode == ERROR_LANGUAGE_PACK) {
                    startInternal(preferOffline = false, continueSession = true)
                    return
                }
                val noSpeech = errorCode == SpeechRecognizer.ERROR_NO_MATCH || errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                if (noSpeech && prefixText.isNotBlank()) {
                    submitResult(prefixText)
                    return
                }
                errorRes = when (errorCode) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_permission_denied
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_no_match
                    ERROR_LANGUAGE_PACK, SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> R.string.voice_unavailable
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.voice_network_error
                    else -> R.string.voice_error
                }
            }
            override fun onEndOfSpeech() {
                stopMeter()
                listening = false
                recognizing = true
            }
            override fun onRmsChanged(rmsdB: Float) {
                if (!listening) return
                if (audioRecord != null) return
                rmsUpdates++
                rmsMin = minOf(rmsMin, rmsdB)
                rmsMax = maxOf(rmsMax, rmsdB)
                val range = rmsMax - rmsMin
                // If system RMS is flat, fall back to AudioRecord meter (may conflict on some devices).
                if (!meterTried && rmsUpdates > 8 && range < 1.5f) {
                    startMeter()
                    return
                }
                val level = ((rmsdB - rmsMin) / range.coerceAtLeast(8f)).coerceIn(0f, 1f)
                mainHandler.post { if (listening) pushSample(level) }
            }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!text.isNullOrEmpty()) {
                    val merged = listOf(prefixText, text).filter { it.isNotBlank() }.joinToString(" ").trim()
                    mainHandler.post { if (listening) heardText = merged }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val appLanguage = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val speechLanguage = if (appLanguage.startsWith("en")) "en-US" else "ru-RU"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 5000L)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        if (Build.VERSION.SDK_INT >= 33) {
            intent.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, buildBiasingStrings())
        }
        listening = true
        rec.startListening(intent)
        // Prefer system RMS; startMeter() is enabled only as fallback from onRmsChanged.
    }

    private fun pushSample(level: Float) {
        // Fast attack, slow decay for a smooth VU-like feel.
        currentLevel = if (level > currentLevel) {
            currentLevel + (level - currentLevel) * 0.35f
        } else {
            currentLevel + (level - currentLevel) * 0.08f
        }
        volumeSamples = (volumeSamples + level).takeLast(MAX_VOLUME_SAMPLES)
    }

    private fun stopMeter() {
        meterRunning = false
        meterThread?.interrupt()
        meterThread = null
        audioRecord?.release()
        audioRecord = null
        meterPeak = 0.005f
        rmsMin = Float.MAX_VALUE
        rmsMax = Float.MIN_VALUE
        rmsUpdates = 0
        meterTried = false
    }

    private fun startMeter() {
        if (meterTried || audioRecord != null || !listening) return
        meterTried = true
        val minBuffer = AudioRecord.getMinBufferSize(
            METER_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                METER_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2
            )
        } catch (_: SecurityException) {
            return
        } catch (_: IllegalArgumentException) {
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return
        }
        try {
            record.startRecording()
        } catch (_: IllegalStateException) {
            record.release()
            return
        }
        audioRecord = record
        meterRunning = true
        val frame = ShortArray(METER_SAMPLE_RATE / 20) // 50 ms
        meterThread = Thread({
            while (meterRunning) {
                val read = try {
                    record.read(frame, 0, frame.size)
                } catch (_: IllegalStateException) {
                    break
                }
                if (read <= 0) continue
                val (level, nextPeak) = voiceLevel(frame, read, meterPeak)
                meterPeak = nextPeak
                mainHandler.post { if (listening) pushSample(level) }
            }
        }, "voice-meter").apply {
            isDaemon = true
            start()
        }
    }
}

internal fun voiceLevel(samples: ShortArray, read: Int, peak: Float): Pair<Float, Float> {
    var sum = 0.0
    for (i in 0 until read) {
        val sample = samples[i].toDouble()
        sum += sample * sample
    }
    val rms = (sqrt(sum / read) / 32768.0).toFloat()
    val nextPeak = maxOf(peak * 0.99f, rms, 0.005f)
    return (rms / nextPeak).coerceIn(0f, 1f) to nextPeak
}

@Composable
fun rememberVoiceRecognizer(onResult: (String) -> Unit): VoiceRecognizer {
    val context = LocalContext.current
    val callback by rememberUpdatedState(onResult)
    val recognizer = remember(context) { VoiceRecognizer(context) { callback(it) } }
    DisposableEffect(recognizer) {
        onDispose { recognizer.destroy() }
    }
    return recognizer
}
