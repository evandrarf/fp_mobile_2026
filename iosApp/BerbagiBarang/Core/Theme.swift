import SwiftUI

// MARK: - Dribbble Reference Palette + First-Class Dark Mode

enum AppColors {
    static let brandGreen = Color(hex: 0x24A841)
    static let alertRed = Color(hex: 0xEF4444)
    static let pendingAmber = Color(hex: 0xD97706)

    static let canvas = Color(light: Color(hex: 0xEFEFEF), dark: Color(hex: 0x0E0E10))
    static let surface = Color(light: Color(hex: 0xFFFFFF), dark: Color(hex: 0x1C1C1E))
    static let surfaceElevated = Color(light: Color(hex: 0xF6F6F6), dark: Color(hex: 0x2C2C2E))
    static let primaryButton = Color(light: Color(hex: 0x000000), dark: Color(hex: 0x24A841))
    static let onPrimaryButton = Color.white

    static let ink = Color(light: Color(hex: 0x000000), dark: Color(hex: 0xFFFFFF))
    static let mutedInk = Color(light: Color(hex: 0x6E6E73), dark: Color(hex: 0x98989D))
    static let outline = Color(light: Color(hex: 0xD1D1D6), dark: Color(hex: 0x38383A))
    static let hairline = Color(light: Color(hex: 0xE2E2E2), dark: Color(hex: 0x2C2C2E))

    static let availableBg = Color(light: Color(hex: 0xE6F6EA), dark: Color(hex: 0x11381B))
    static let availableFg = Color(light: Color(hex: 0x145C24), dark: Color(hex: 0x86EFAC))
    static let pendingBg = Color(light: Color(hex: 0xFEF3C7), dark: Color(hex: 0x3F2A06))
    static let pendingFg = Color(light: Color(hex: 0xB45309), dark: Color(hex: 0xFCD34D))
    static let donatedBg = Color(light: Color(hex: 0x3A3A3C), dark: Color(hex: 0x3A3A3C))
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }

    init(light: Color, dark: Color) {
        self.init(UIColor { traits in
            traits.userInterfaceStyle == .dark ? UIColor(dark) : UIColor(light)
        })
    }
}

// MARK: - Native Helvetica Neue Typography Scale

enum AppFont {
    static func display(_ size: CGFloat = 28) -> Font { .custom("HelveticaNeue-Bold", size: size) }
    static func headline(_ size: CGFloat = 22) -> Font { .custom("HelveticaNeue-Medium", size: size) }
    static func title(_ size: CGFloat = 17) -> Font { .custom("HelveticaNeue-Medium", size: size) }
    static func titleBold(_ size: CGFloat = 17) -> Font { .custom("HelveticaNeue-Bold", size: size) }
    static func body(_ size: CGFloat = 15) -> Font { .custom("HelveticaNeue", size: size) }
    static func bodyMedium(_ size: CGFloat = 15) -> Font { .custom("HelveticaNeue-Medium", size: size) }
    static func caption(_ size: CGFloat = 13) -> Font { .custom("HelveticaNeue", size: size) }
    static func label(_ size: CGFloat = 12) -> Font { .custom("HelveticaNeue-Medium", size: size) }
    static func labelBold(_ size: CGFloat = 12) -> Font { .custom("HelveticaNeue-Bold", size: size) }
}

// MARK: - Reusable UI Components

/// Full-width cover image that never overflows parent layout bounds even for ultra-wide photos.
struct RemoteCoverImage: View {
    let url: String
    let height: CGFloat
    var cornerRadius: CGFloat = 20

    var body: some View {
        AppColors.surface
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .overlay {
                AsyncImage(url: URL(string: url)) { phase in
                    if case .success(let img) = phase {
                        img.resizable().scaledToFill()
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
    }
}

struct LocalCoverImage: View {
    let image: UIImage
    let height: CGFloat
    var cornerRadius: CGFloat = 20

    var body: some View {
        AppColors.surface
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .overlay {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
            }
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
    }
}

struct StatusBadgeView: View {
    let isAvailable: Bool
    let isPending: Bool
    let label: String

    private var bg: Color {
        if isPending { return AppColors.pendingAmber }
        if isAvailable { return AppColors.brandGreen }
        return AppColors.donatedBg
    }

    var body: some View {
        Text(label)
            .font(AppFont.label(11))
            .foregroundStyle(.white)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(bg, in: Capsule())
    }
}

struct CategoryBadgeView: View {
    let category: String

    var body: some View {
        Text(category)
            .font(AppFont.label(11))
            .foregroundStyle(AppColors.ink)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(AppColors.surface, in: Capsule())
            .overlay(Capsule().stroke(AppColors.hairline, lineWidth: 0.75))
    }
}

struct SimilarityBadgeView: View {
    let percent: Int

    private var bg: Color {
        if percent >= 78 { return AppColors.brandGreen }
        if percent >= 72 { return Color.black }
        return AppColors.pendingAmber
    }

    var body: some View {
        Text("\(percent)% Cocok")
            .font(AppFont.labelBold(11))
            .foregroundStyle(.white)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(bg, in: Capsule())
    }
}

struct FriendlyErrorCardView: View {
    let title: String
    let message: String
    var onRetry: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 32))
                .foregroundStyle(AppColors.alertRed)
            Text(title)
                .font(AppFont.titleBold(16))
                .foregroundStyle(AppColors.ink)
            Text(message)
                .font(AppFont.caption(13))
                .foregroundStyle(AppColors.mutedInk)
                .multilineTextAlignment(.center)
            if let onRetry {
                Button(action: onRetry) {
                    Text("Coba Lagi")
                        .font(AppFont.labelBold(14))
                        .foregroundStyle(AppColors.onPrimaryButton)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 10)
                        .background(AppColors.primaryButton, in: Capsule())
                }
                .padding(.top, 4)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity)
        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(AppColors.hairline, lineWidth: 1)
        )
    }
}

/// Authentic 4-color Google "G" mark drawn with SwiftUI Canvas
struct GoogleLogoMark: View {
    var size: CGFloat = 20

    var body: some View {
        Canvas { ctx, sz in
            let s = min(sz.width, sz.height)
            let center = CGPoint(x: sz.width / 2, y: sz.height / 2)
            let radius = s * 0.42
            let strokeWidth = s * 0.19

            func arc(start: Double, end: Double, color: Color) {
                var path = Path()
                path.addArc(
                    center: center,
                    radius: radius,
                    startAngle: .degrees(start),
                    endAngle: .degrees(end),
                    clockwise: false
                )
                ctx.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: strokeWidth, lineCap: .butt))
            }

            arc(start: -45, end: 45, color: Color(hex: 0x4285F4))
            arc(start: 45, end: 145, color: Color(hex: 0x34A853))
            arc(start: 145, end: 215, color: Color(hex: 0xFBBC05))
            arc(start: 215, end: 315, color: Color(hex: 0xEA4335))

            var bar = Path()
            bar.move(to: CGPoint(x: center.x, y: center.y))
            bar.addLine(to: CGPoint(x: center.x + radius + strokeWidth * 0.42, y: center.y))
            ctx.stroke(bar, with: .color(Color(hex: 0x4285F4)), style: StrokeStyle(lineWidth: strokeWidth * 0.9, lineCap: .butt))
        }
        .frame(width: size, height: size)
    }
}

struct ToastBannerView: View {
    let message: String

    var body: some View {
        Text(message)
            .font(AppFont.bodyMedium(13))
            .foregroundStyle(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(Color(hex: 0x1C1C1E).opacity(0.95), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .stroke(Color.white.opacity(0.12), lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.2), radius: 10, y: 4)
            .padding(.horizontal, 20)
    }
}

enum FriendlyError {
    static func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        let ns = error as NSError
        if ns.domain == NSURLErrorDomain && ns.code == NSURLErrorCancelled { return true }
        return false
    }

    static func format(_ error: Error?, fallback: String = "Terjadi kesalahan. Silakan coba lagi.") -> String {
        guard let error else { return fallback }
        let raw = error.localizedDescription
        if raw.isEmpty { return fallback }
        let lower = raw.lowercased()
        if lower.contains("invalid login credentials") {
            return "Email atau password salah. Periksa kembali akun Anda."
        }
        if lower.contains("email not confirmed") {
            return "Email belum dikonfirmasi. Cek kotak masuk email Anda."
        }
        if lower.contains("user already registered") {
            return "Email ini sudah terdaftar. Silakan masuk."
        }
        if lower.contains("row-level security") || lower.contains("42501") {
            return "Anda tidak memiliki izin untuk aksi ini."
        }
        if lower.contains("offline") || lower.contains("network") || lower.contains("timed out") {
            return "Tidak dapat terhubung ke server. Periksa koneksi internet Anda."
        }
        return String(raw.prefix(180))
    }
}

enum IndonesianDateFormatter {
    private static let isoWithFractional: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let isoBasic: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f
    }()

    private static let displayDate: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "id_ID")
        f.dateFormat = "d MMM yyyy, HH:mm"
        return f
    }()

    private static let timeOnly: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "id_ID")
        f.dateFormat = "HH:mm"
        return f
    }()

    static func parse(_ iso: String?) -> Date? {
        guard let iso, !iso.isEmpty else { return nil }
        return isoWithFractional.date(from: iso) ?? isoBasic.date(from: iso)
    }

    static func formatDateTime(_ iso: String?) -> String? {
        guard let d = parse(iso) else { return nil }
        return displayDate.string(from: d)
    }

    static func formatTime(_ iso: String?) -> String? {
        guard let d = parse(iso) else { return nil }
        return timeOnly.string(from: d)
    }
}

func categorySymbol(for category: String) -> String {
    switch category.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "semua": return "square.grid.2x2"
    case "pakaian": return "tshirt"
    case "elektronik": return "desktopcomputer"
    case "buku": return "book"
    case "perabot": return "chair.lounge"
    case "sudah didonasikan": return "checkmark.seal"
    default: return "shippingbox"
    }
}
