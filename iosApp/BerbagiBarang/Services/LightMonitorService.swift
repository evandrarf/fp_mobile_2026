import Combine
import CoreGraphics
import SwiftUI
import UIKit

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

/// Memantau indikator kecerahan lingkungan iOS (melalui UIScreen.brightness yang dikendalikan
/// Ambient Light Sensor pada Auto-Brightness) serta menganalisis kecerahan (perceptual luminance)
/// foto donasi untuk memicu auto-warning jika foto terlalu gelap.
@MainActor
final class LightMonitorService: ObservableObject {
    static let photoTooDarkLuminance: Double = 65.0
    static let photoDimLuminance: Double = 95.0
    static let lowAmbientBrightnessThreshold: CGFloat = 0.25

    @Published private(set) var screenBrightness: CGFloat = UIScreen.main.brightness
    private var cancellable: AnyCancellable?

    var isLowAmbientLight: Bool {
        screenBrightness < Self.lowAmbientBrightnessThreshold
    }

    var brightnessPercent: Int {
        min(100, max(0, Int((screenBrightness * 100).rounded())))
    }

    var statusLabel: String {
        isLowAmbientLight ? "Cahaya redup" : "Cahaya cukup"
    }

    init() {
        screenBrightness = UIScreen.main.brightness
        cancellable = NotificationCenter.default
            .publisher(for: UIScreen.brightnessDidChangeNotification)
            .receive(on: RunLoop.main)
            .sink { [weak self] _ in
                self?.screenBrightness = UIScreen.main.brightness
            }
    }

    func refresh() {
        screenBrightness = UIScreen.main.brightness
    }

    nonisolated static func analyzePhoto(_ image: UIImage) -> PhotoBrightnessReport? {
        guard let cgImage = image.cgImage else { return nil }
        let size = 48
        let bytesPerPixel = 4
        let bytesPerRow = size * bytesPerPixel
        var rawData = [UInt8](repeating: 0, count: size * bytesPerRow)

        guard let colorSpace = CGColorSpace(name: CGColorSpace.sRGB),
              let ctx = CGContext(
                data: &rawData,
                width: size,
                height: size,
                bitsPerComponent: 8,
                bytesPerRow: bytesPerRow,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
              ) else {
            return nil
        }

        ctx.interpolationQuality = .low
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: size, height: size))

        var sum: Double = 0
        let pixelCount = size * size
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
