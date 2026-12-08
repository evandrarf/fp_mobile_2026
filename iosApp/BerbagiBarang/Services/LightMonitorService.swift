import AVFoundation
import CoreGraphics
import SwiftUI
import UIKit

enum AmbientLightLevel: Equatable, Sendable {
    case needsPermission
    case unavailable
    case waiting
    case dark
    case moderate
    case bright
}

enum PhotoBrightnessLevel: Equatable, Sendable {
    case tooDark
    case slightlyDim
    case good
}

struct PhotoBrightnessReport: Equatable, Sendable {
    let averageLuminance: Double // 0...255
    let level: PhotoBrightnessLevel

    var brightnessPercent: Int {
        min(100, max(0, Int(((averageLuminance / 255.0) * 100.0).rounded())))
    }

    var shouldWarn: Bool { level != .good }

    var warningTitle: String {
        switch level {
        case .tooDark:
            return "Foto Terlalu Gelap (\(brightnessPercent)%)"
        case .slightlyDim:
            return "Foto Agak Redup (\(brightnessPercent)%)"
        case .good:
            return "Pencahayaan Foto Baik (\(brightnessPercent)%)"
        }
    }

    var warningMessage: String {
        switch level {
        case .tooDark:
            return "Detail barang sulit terlihat oleh AI dan calon penerima. Sebaiknya nyalakan flash/lampu lalu foto ulang."
        case .slightlyDim:
            return "Foto agak gelap. Pastikan warna dan kondisi barang tetap terlihat jelas sebelum diunggah."
        case .good:
            return "Pencahayaan foto sudah cukup jelas untuk analisis AI."
        }
    }
}

/// Sensor cahaya optik real-time untuk iOS menggunakan telemetri auto-exposure `AVCaptureDevice`
/// (aperture, exposureDuration, ISO -> EV100 -> estimasi lux), ditambah analisis kecerahan foto.
@MainActor
final class LightMonitorService: ObservableObject {
    static let lowLightLuxThreshold: Double = 40.0
    static let brightLightLuxThreshold: Double = 150.0
    static let photoTooDarkLuminance: Double = 65.0
    static let photoDimLuminance: Double = 95.0

    @Published private(set) var estimatedLux: Double?
    @Published private(set) var level: AmbientLightLevel = .waiting

    private let sessionQueue = DispatchQueue(label: "com.berbagibarang.lightmeter.session")
    private var captureSession: AVCaptureSession?
    private var captureDevice: AVCaptureDevice?
    private var pollingTask: Task<Void, Never>?
    private var isRunning = false

    var luxRounded: Int? {
        guard let estimatedLux, estimatedLux.isFinite else { return nil }
        return max(0, Int(estimatedLux.rounded()))
    }

    var isLowAmbientLight: Bool {
        level == .dark
    }

    var statusLabel: String {
        switch level {
        case .needsPermission:
            return "Aktifkan Sensor Cahaya"
        case .unavailable:
            return "Analisis foto aktif"
        case .waiting:
            return "Membaca cahaya..."
        case .dark:
            return "Cahaya redup (\(luxRounded ?? 0) lux)"
        case .moderate:
            return "Cahaya cukup (\(luxRounded ?? 0) lux)"
        case .bright:
            return "Cahaya terang (\(luxRounded ?? 0) lux)"
        }
    }

    func startIfAuthorized() {
        let auth = AVCaptureDevice.authorizationStatus(for: .video)
        switch auth {
        case .authorized:
            startCaptureMeter()
        case .notDetermined:
            level = .needsPermission
            estimatedLux = nil
        default:
            level = .unavailable
            estimatedLux = nil
        }
    }

    func requestPermissionAndStart() async {
        let auth = AVCaptureDevice.authorizationStatus(for: .video)
        if auth == .authorized {
            startCaptureMeter()
            return
        }
        if auth == .notDetermined {
            let granted = await AVCaptureDevice.requestAccess(for: .video)
            if granted {
                startCaptureMeter()
            } else {
                level = .unavailable
            }
        } else {
            level = .unavailable
        }
    }

    private func startCaptureMeter() {
        guard !isRunning else { return }
        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back)
                ?? AVCaptureDevice.default(for: .video) else {
            level = .unavailable
            estimatedLux = nil
            return
        }

        isRunning = true
        if estimatedLux == nil {
            level = .waiting
        }

        let session = AVCaptureSession()
        session.beginConfiguration()
        session.sessionPreset = .low

        do {
            let input = try AVCaptureDeviceInput(device: device)
            guard session.canAddInput(input) else {
                session.commitConfiguration()
                isRunning = false
                level = .unavailable
                return
            }
            session.addInput(input)

            // VideoDataOutput ringan diperlukan agar ISP iPhone terus memperbarui ISO & exposureDuration secara real-time
            let output = AVCaptureVideoDataOutput()
            output.alwaysDiscardsLateVideoFrames = true
            if session.canAddOutput(output) {
                session.addOutput(output)
            }
            session.commitConfiguration()

            if device.isExposureModeSupported(.continuousAutoExposure) {
                try? device.lockForConfiguration()
                device.exposureMode = .continuousAutoExposure
                device.unlockForConfiguration()
            }
        } catch {
            session.commitConfiguration()
            isRunning = false
            level = .unavailable
            return
        }

        captureSession = session
        captureDevice = device

        sessionQueue.async {
            session.startRunning()
        }

        pollingTask?.cancel()
        pollingTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 350_000_000)
                guard let self, self.isRunning, let dev = self.captureDevice else { break }
                if let lux = Self.computeEstimatedLux(from: dev) {
                    self.estimatedLux = lux
                    self.level = Self.classifyLux(lux)
                }
            }
        }
    }

    func stop() {
        isRunning = false
        pollingTask?.cancel()
        pollingTask = nil

        let session = captureSession
        captureSession = nil
        captureDevice = nil
        if let session {
            sessionQueue.async {
                if session.isRunning {
                    session.stopRunning()
                }
            }
        }
    }

    private static func computeEstimatedLux(from device: AVCaptureDevice) -> Double? {
        let durationSec = CMTimeGetSeconds(device.exposureDuration)
        let iso = Double(device.iso)
        let aperture = Double(device.lensAperture)
        guard durationSec.isFinite, durationSec > 0.00001,
              iso.isFinite, iso > 0,
              aperture.isFinite, aperture > 0 else {
            return nil
        }

        // EV100 = log2(N^2 / t) - log2(ISO / 100), Lux ≈ 2.5 * 2^EV100
        let ev100 = log2((aperture * aperture) / durationSec) - log2(iso / 100.0)
        let lux = 2.5 * pow(2.0, ev100)
        guard lux.isFinite, lux >= 0 else { return nil }
        return min(lux, 100_000)
    }

    private static func classifyLux(_ lux: Double) -> AmbientLightLevel {
        if lux < lowLightLuxThreshold { return .dark }
        if lux < brightLightLuxThreshold { return .moderate }
        return .bright
    }

    nonisolated static func analyzePhoto(_ image: UIImage) -> PhotoBrightnessReport? {
        let side = 48
        let targetSize = CGSize(width: side, height: side)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let resized = renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }
        guard let cgImage = resized.cgImage else { return nil }

        let bytesPerPixel = 4
        let bytesPerRow = side * bytesPerPixel
        var rawData = [UInt8](repeating: 0, count: side * bytesPerRow)

        guard let colorSpace = CGColorSpace(name: CGColorSpace.sRGB),
              let ctx = CGContext(
                data: &rawData,
                width: side,
                height: side,
                bitsPerComponent: 8,
                bytesPerRow: bytesPerRow,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
              ) else {
            return nil
        }

        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: side, height: side))

        var sum: Double = 0
        let pixelCount = side * side
        for i in 0..<pixelCount {
            let offset = i * bytesPerPixel
            let r = Double(rawData[offset])
            let g = Double(rawData[offset + 1])
            let b = Double(rawData[offset + 2])
            sum += 0.299 * r + 0.587 * g + 0.114 * b
        }

        let avg = pixelCount > 0 ? sum / Double(pixelCount) : 128.0
        let level: PhotoBrightnessLevel
        if avg < photoTooDarkLuminance {
            level = .tooDark
        } else if avg < photoDimLuminance {
            level = .slightlyDim
        } else {
            level = .good
        }
        return PhotoBrightnessReport(averageLuminance: avg, level: level)
    }
}
