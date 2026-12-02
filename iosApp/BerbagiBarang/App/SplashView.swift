import SwiftUI

struct SplashView: View {
    @State private var iconScale: CGFloat = 0.82
    @State private var contentOpacity: Double = 0.0

    var body: some View {
        ZStack {
            AppColors.brandGreen.ignoresSafeArea()

            VStack(spacing: 0) {
                Spacer()

                VStack(spacing: 0) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 28, style: .continuous)
                            .fill(Color.white.opacity(0.16))
                            .overlay(
                                RoundedRectangle(cornerRadius: 28, style: .continuous)
                                    .stroke(Color.white.opacity(0.28), lineWidth: 1)
                            )
                            .frame(width: 96, height: 96)

                        Image(systemName: "gift.fill")
                            .font(.system(size: 44, weight: .semibold))
                            .foregroundStyle(.white)
                    }
                    .scaleEffect(iconScale)

                    Spacer().frame(height: 22)

                    Text("BerbagiBarang")
                        .font(AppFont.display(30))
                        .tracking(-0.6)
                        .foregroundStyle(.white)

                    Spacer().frame(height: 6)

                    Text("Berbagi di sekitarmu")
                        .font(AppFont.body(15))
                        .foregroundStyle(Color.white.opacity(0.86))
                }
                .opacity(contentOpacity)

                Spacer()

                ProgressView()
                    .tint(Color.white.opacity(0.85))
                    .padding(.bottom, 44)
                    .opacity(contentOpacity)
            }
        }
        .onAppear {
            withAnimation(.spring(response: 0.55, dampingFraction: 0.68)) {
                iconScale = 1.0
            }
            withAnimation(.easeOut(duration: 0.42)) {
                contentOpacity = 1.0
            }
        }
    }
}
