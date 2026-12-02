// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import AVFoundation

/// Says navigation instructions, lowering other audio (music, podcasts) while it speaks and
/// bringing it back up after. Speaks with the phone locked when the app declares the `audio`
/// background mode. The API's instructions are English.
/// Used from the main thread only; the delegate calls hop back to it.
final class Speech: NSObject, AVSpeechSynthesizerDelegate, @unchecked Sendable {
    private let synthesizer = AVSpeechSynthesizer()

    override init() {
        super.init()
        synthesizer.delegate = self
    }

    /// The newest instruction replaces one still being said: it is the one that matters now.
    func say(_ text: String) {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers, .interruptSpokenAudioAndMixWithOthers])
        try? session.setActive(true)
        if synthesizer.isSpeaking { synthesizer.stopSpeaking(at: .immediate) }
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = AVSpeechSynthesisVoice(language: "en-US")
        synthesizer.speak(utterance)
    }

    func stop() {
        synthesizer.stopSpeaking(at: .immediate)
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        release()
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        release()
    }

    /// Other audio comes back up, unless a newer instruction is being said.
    private func release() {
        DispatchQueue.main.async { [self] in
            guard !synthesizer.isSpeaking else { return }
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
    }
}
