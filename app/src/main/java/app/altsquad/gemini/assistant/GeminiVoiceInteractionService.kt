package app.altsquad.gemini.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import app.altsquad.gemini.MainActivity

object AssistantConstants {
    const val EXTRA_START_ASSISTANT = "app.altsquad.gemini.START_ASSISTANT"
    const val EXTRA_START_LIVE = "app.altsquad.gemini.START_LIVE"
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
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AssistantConstants.EXTRA_START_ASSISTANT, true)
        }
        runCatching {
            startAssistantActivity(launchIntent)
        }.onFailure {
            runCatching {
                context.startActivity(launchIntent)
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
