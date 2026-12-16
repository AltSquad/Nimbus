package app.altsquad.gemini.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

object AssistantConstants {
    const val EXTRA_START_ASSISTANT = "app.altsquad.gemini.START_ASSISTANT"
}

class GeminiVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}

class GeminiVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return GeminiVoiceInteractionSession(this)
    }
}

class GeminiVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (screenshot != null) {
            AssistantOverlayHolder.pendingScreenshot = screenshot
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val overlayIntent = Intent(context, AssistantOverlayActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
        }
        runCatching {
            startAssistantActivity(overlayIntent)
        }.onFailure {
            runCatching {
                context.startActivity(overlayIntent)
            }
        }
        hide()
    }
}

class GeminiRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching {
            listener?.readyForSpeech(Bundle.EMPTY)
            listener?.error(SpeechRecognizer.ERROR_NO_MATCH)
        }
    }

    override fun onStopListening(listener: Callback?) {
        runCatching {
            listener?.endOfSpeech()
        }
    }

    override fun onCancel(listener: Callback?) = Unit
}
