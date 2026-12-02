// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose.internal

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Says navigation instructions with the system text-to-speech engine, lowering other audio (music,
 * podcasts) while it speaks. The API's instructions are English.
 */
internal class Speech(context: Context) {
    private var ready = false
    private var pending: String? = null
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.US
            ready = true
            pending?.let { say(it) }
            pending = null
        }
    }.apply {
        setAudioAttributes(attributes)
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = release()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = release()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = release()
        })
    }

    /** Other audio comes back up, unless a newer instruction is being said. */
    private fun release() {
        if (!tts.isSpeaking) audio?.abandonAudioFocusRequest(focus)
    }

    /** The newest instruction replaces one still being said: it is the one that matters now. */
    fun say(text: String) {
        if (!ready) {
            pending = text
            return
        }
        audio?.requestAudioFocus(focus)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, text.hashCode().toString())
    }

    fun stop() {
        tts.stop()
        audio?.abandonAudioFocusRequest(focus)
    }

    fun shutdown() {
        tts.shutdown()
        audio?.abandonAudioFocusRequest(focus)
    }
}
