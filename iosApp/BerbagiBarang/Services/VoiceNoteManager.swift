import AVFoundation
import Foundation

struct RecordedVoiceClip: Sendable {
    let data: Data
    let durationSec: Int
}

func formatAudioDuration(_ seconds: Int) -> String {
    let safe = max(0, seconds)
    let mins = safe / 60
    let secs = safe % 60
    return String(format: "%d:%02d", mins, secs)
}

/// Mengelola perekaman pesan suara (.m4a AAC kompatibel lintas Android & iOS)
/// serta pemutaran audio via AVPlayer untuk bubble chat.
@MainActor
final class VoiceNoteManager: NSObject, ObservableObject {
    @Published private(set) var isRecording = false
    @Published private(set) var recordingSeconds = 0
    @Published private(set) var micAmplitude: CGFloat = 0.15

    @Published private(set) var playingMessageId: String?
    @Published private(set) var isPlaying = false
    @Published private(set) var playbackProgress: Double = 0
    @Published private(set) var currentPlaybackSec = 0

    private var recorder: AVAudioRecorder?
    private var recordingURL: URL?
    private var recordingStartDate: Date?
    private var meterTask: Task<Void, Never>?

    private var player: AVPlayer?
    private var timeObserver: Any?
    private var endObserver: NSObjectProtocol?

    var onAutoStopMaxDuration: (() -> Void)?

    // MARK: - Recording

    func requestPermissionAndStart() async throws {
        let granted = await AVAudioApplication.requestRecordPermission()
        guard granted else {
            throw NSError(
                domain: "VoiceNoteManager",
                code: 403,
                userInfo: [NSLocalizedDescriptionKey: "Izin mikrofon diperlukan untuk merekam pesan suara."]
            )
        }
        try startRecording()
    }

    func startRecording() throws {
        stopPlayback()
        cancelRecording()

        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetooth])
        try session.setActive(true)

        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("voice_\(Int(Date().timeIntervalSince1970 * 1000)).m4a")

        let settings: [String: Any] = [
            AVFormatIDKey: Int(kAudioFormatMPEG4AAC),
            AVSampleRateKey: 44_100,
            AVNumberOfChannelsKey: 1,
            AVEncoderAudioQualityKey: AVAudioQuality.medium.rawValue
        ]

        let rec = try AVAudioRecorder(url: url, settings: settings)
        rec.isMeteringEnabled = true
        guard rec.record(forDuration: 60) else {
            throw NSError(
                domain: "VoiceNoteManager",
                code: -1,
                userInfo: [NSLocalizedDescriptionKey: "Gagal memulai rekaman mikrofon."]
            )
        }

        recorder = rec
        recordingURL = url
        recordingStartDate = Date()
        isRecording = true
        recordingSeconds = 0
        micAmplitude = 0.15

        meterTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 120_000_000)
                guard let self, self.isRecording, let rec = self.recorder else { break }
                rec.updateMeters()
                let power = rec.averagePower(forChannel: 0) // -160 .. 0 dB
                let normalized = max(0.1, min(1.0, CGFloat((power + 50) / 50)))
                self.micAmplitude = normalized
                if let start = self.recordingStartDate {
                    let secs = Int(Date().timeIntervalSince(start))
                    self.recordingSeconds = secs
                    if secs >= 60 {
                        self.onAutoStopMaxDuration?()
                        break
                    }
                }
            }
        }
    }

    func stopRecordingAndRead() -> RecordedVoiceClip? {
        meterTask?.cancel()
        meterTask = nil

        let rec = recorder
        let url = recordingURL
        let elapsed = recordingStartDate.map { max(1, Int(Date().timeIntervalSince($0))) } ?? 1

        recorder = nil
        recordingURL = nil
        recordingStartDate = nil
        isRecording = false
        recordingSeconds = 0
        micAmplitude = 0.15

        rec?.stop()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)

        guard let url,
              let data = try? Data(contentsOf: url),
              data.count >= 512 else {
            if let url { try? FileManager.default.removeItem(at: url) }
            return nil
        }

        try? FileManager.default.removeItem(at: url)
        return RecordedVoiceClip(data: data, durationSec: elapsed)
    }

    func cancelRecording() {
        meterTask?.cancel()
        meterTask = nil
        recorder?.stop()
        recorder = nil
        if let url = recordingURL {
            try? FileManager.default.removeItem(at: url)
        }
        recordingURL = nil
        recordingStartDate = nil
        isRecording = false
        recordingSeconds = 0
        micAmplitude = 0.15
    }

    // MARK: - Playback

    func togglePlay(messageId: String, audioUrl: String) {
        if playingMessageId == messageId, let player {
            if isPlaying {
                player.pause()
                isPlaying = false
            } else {
                player.play()
                isPlaying = true
            }
            return
        }

        stopPlayback()
        guard let url = URL(string: audioUrl) else { return }

        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio)
        try? session.setActive(true)

        let item = AVPlayerItem(url: url)
        let newPlayer = AVPlayer(playerItem: item)
        self.player = newPlayer
        self.playingMessageId = messageId
        self.isPlaying = true
        self.playbackProgress = 0
        self.currentPlaybackSec = 0

        let interval = CMTime(seconds: 0.12, preferredTimescale: 600)
        timeObserver = newPlayer.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            Task { @MainActor [weak self] in
                guard let self, let currentItem = self.player?.currentItem else { return }
                let dur = CMTimeGetSeconds(currentItem.duration)
                let cur = CMTimeGetSeconds(time)
                if cur.isFinite && cur >= 0 {
                    self.currentPlaybackSec = Int(cur)
                }
                if dur.isFinite && dur > 0 && cur.isFinite {
                    self.playbackProgress = min(1.0, max(0.0, cur / dur))
                }
            }
        }

        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.stopPlayback()
            }
        }

        newPlayer.play()
    }

    func stopPlayback() {
        if let obs = timeObserver, let player {
            player.removeTimeObserver(obs)
        }
        timeObserver = nil
        if let endObs = endObserver {
            NotificationCenter.default.removeObserver(endObs)
        }
        endObserver = nil
        player?.pause()
        player = nil
        playingMessageId = nil
        isPlaying = false
        playbackProgress = 0
        currentPlaybackSec = 0
    }

    func cleanup() {
        cancelRecording()
        stopPlayback()
    }
}
