import MapKit
import SwiftUI

struct RouteNavigationView: View {
    let destination: NavDestination

    @Environment(\.dismiss) private var dismiss
    @StateObject private var nav: RouteNavigationManager

    @State private var cameraPosition: MapCameraPosition
    @State private var showStepsList = false

    init(destination: NavDestination) {
        self.destination = destination
        _nav = StateObject(wrappedValue: RouteNavigationManager(destination: destination))
        _cameraPosition = State(
            initialValue: .region(
                MKCoordinateRegion(
                    center: destination.coordinate,
                    span: MKCoordinateSpan(latitudeDelta: 0.02, longitudeDelta: 0.02)
                )
            )
        )
    }

    var body: some View {
        ZStack {
            // Peta MapKit Interaktif + Polyline Rute
            Map(position: $cameraPosition) {
                UserAnnotation()

                if let route = nav.route {
                    MapPolyline(route.polyline)
                        .stroke(.white, style: StrokeStyle(lineWidth: 10, lineCap: .round, lineJoin: .round))
                    MapPolyline(route.polyline)
                        .stroke(AppColors.brandGreen, style: StrokeStyle(lineWidth: 6, lineCap: .round, lineJoin: .round))
                }

                if nav.isGuiding, let step = nav.activeStep, !step.isArrival {
                    Annotation("", coordinate: step.coordinate) {
                        Circle()
                            .fill(Color(hex: 0x111827))
                            .frame(width: 14, height: 14)
                            .overlay(Circle().stroke(.white, lineWidth: 3))
                            .shadow(color: .black.opacity(0.25), radius: 3)
                    }
                }

                Annotation(destination.title, coordinate: destination.coordinate) {
                    ZStack {
                        Circle()
                            .fill(AppColors.alertRed)
                            .frame(width: 34, height: 34)
                            .overlay(Circle().stroke(.white, lineWidth: 2.5))
                            .shadow(color: .black.opacity(0.28), radius: 5, y: 2)
                        Image(systemName: "flag.fill")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundStyle(.white)
                    }
                }
            }
            .mapStyle(.standard(elevation: .realistic))
            .ignoresSafeArea()
            .simultaneousGesture(
                DragGesture().onChanged { _ in
                    if nav.followUser {
                        nav.followUser = false
                    }
                }
            )

            // Overlay Atas & Bawah
            VStack(spacing: 0) {
                // HEADER ATAS: Preview Mode vs Live Turn-by-Turn Banner
                if nav.isGuiding, let step = nav.activeStep {
                    turnByTurnBanner(step: step)
                        .padding(.horizontal, 14)
                        .padding(.top, 8)
                } else {
                    previewTopBar
                        .padding(.horizontal, 14)
                        .padding(.top, 8)
                }

                Spacer()

                // Tombol Kontrol Floating Kanan
                HStack {
                    Spacer()
                    VStack(spacing: 10) {
                        if !nav.isGuiding {
                            floatingMapButton(
                                icon: nav.voiceEnabled ? "speaker.wave.2.fill" : "speaker.slash.fill",
                                foreground: AppColors.ink,
                                background: AppColors.surface
                            ) {
                                nav.toggleVoice()
                            }
                        }

                        floatingMapButton(
                            icon: "arrow.up.left.and.arrow.down.right",
                            foreground: AppColors.ink,
                            background: AppColors.surface
                        ) {
                            fitFullRoute()
                        }

                        floatingMapButton(
                            icon: "location.fill",
                            foreground: nav.followUser ? .white : AppColors.ink,
                            background: nav.followUser ? AppColors.brandGreen : AppColors.surface
                        ) {
                            recenterOnUser()
                        }

                        floatingMapButton(
                            icon: "arrow.up.right.square",
                            foreground: AppColors.ink,
                            background: AppColors.surface
                        ) {
                            openExternalAppleMaps()
                        }
                    }
                    .padding(.trailing, 14)
                    .padding(.bottom, 12)
                }

                // PANEL BAWAH: ETA, Daftar Arah Belokan, & CTA Pengarahan
                bottomControlSheet
            }
        }
        .onAppear {
            nav.startLocationAndRoute()
        }
        .onDisappear {
            nav.cleanup()
        }
        .onChange(of: nav.route?.distance) { _, _ in
            if !nav.isGuiding {
                fitFullRoute()
            }
        }
        .onChange(of: nav.userLocation) { _, newLoc in
            guard nav.followUser, let loc = newLoc else { return }
            withAnimation(.easeInOut(duration: 0.45)) {
                if nav.isGuiding {
                    let heading = loc.course >= 0 ? loc.course : 0
                    cameraPosition = .camera(
                        MapCamera(
                            centerCoordinate: loc.coordinate,
                            distance: 450,
                            heading: heading,
                            pitch: 45
                        )
                    )
                } else {
                    cameraPosition = .region(
                        MKCoordinateRegion(
                            center: loc.coordinate,
                            span: MKCoordinateSpan(latitudeDelta: 0.008, longitudeDelta: 0.008)
                        )
                    )
                }
            }
        }
    }

    // MARK: - Top Preview Bar

    private var previewTopBar: some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(AppColors.ink)
                        .frame(width: 36, height: 36)
                        .background(AppColors.surfaceElevated, in: Circle())
                }
                .buttonStyle(.plain)

                VStack(alignment: .leading, spacing: 2) {
                    Text(destination.title)
                        .font(AppFont.titleBold(15))
                        .foregroundStyle(AppColors.ink)
                        .lineLimit(1)
                    Text("Dari Lokasi Anda → \(destination.areaLabel)")
                        .font(AppFont.caption(12))
                        .foregroundStyle(AppColors.mutedInk)
                        .lineLimit(1)
                }

                Spacer(minLength: 4)

                if nav.isLoading {
                    ProgressView()
                        .tint(AppColors.brandGreen)
                }
            }

            // Switcher Mode Perjalanan (Kendaraan vs Jalan Kaki)
            HStack(spacing: 8) {
                ForEach(NavTravelMode.allCases) { mode in
                    let isSelected = nav.travelMode == mode
                    Button {
                        nav.switchTravelMode(mode)
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: mode.systemImage)
                                .font(.system(size: 13, weight: .semibold))
                            Text(mode.label)
                                .font(AppFont.labelBold(13))
                        }
                        .foregroundStyle(isSelected ? AppColors.onPrimaryButton : AppColors.ink)
                        .frame(maxWidth: .infinity)
                        .frame(height: 36)
                        .background(
                            isSelected ? AppColors.primaryButton : AppColors.surfaceElevated,
                            in: Capsule()
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(12)
        .background(AppColors.surface.opacity(0.96), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .shadow(color: .black.opacity(0.16), radius: 12, y: 4)
    }

    // MARK: - Top Turn-by-Turn Guidance Banner

    private func turnByTurnBanner(step: NavRouteStep) -> some View {
        VStack(spacing: 6) {
            HStack(spacing: 12) {
                ZStack {
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .fill(Color.white.opacity(0.18))
                        .frame(width: 52, height: 52)
                    Image(systemName: nav.hasArrived ? "checkmark.circle.fill" : step.symbolName)
                        .font(.system(size: 26, weight: .bold))
                        .foregroundStyle(.white)
                }

                VStack(alignment: .leading, spacing: 3) {
                    Text(
                        nav.isLoading ? "Menghitung ulang rute..."
                        : nav.hasArrived ? "Anda Telah Tiba"
                        : RouteNavigationManager.formatDistance(nav.distanceToActiveTurnMeters)
                    )
                    .font(AppFont.display(22))
                    .foregroundStyle(.white)

                    Text(step.instruction)
                        .font(AppFont.bodyMedium(14))
                        .foregroundStyle(.white.opacity(0.92))
                        .lineLimit(2)
                }

                Spacer(minLength: 4)

                VStack(spacing: 6) {
                    Button {
                        nav.toggleVoice()
                    } label: {
                        Image(systemName: nav.voiceEnabled ? "speaker.wave.2.fill" : "speaker.slash.fill")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 34, height: 34)
                            .background(Color.white.opacity(0.16), in: Circle())
                    }
                    .buttonStyle(.plain)

                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 34, height: 34)
                            .background(Color.white.opacity(0.16), in: Circle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(14)
            .background(
                (nav.hasArrived ? AppColors.brandGreen : Color(hex: 0x111827)),
                in: RoundedRectangle(cornerRadius: 22, style: .continuous)
            )
            .shadow(color: .black.opacity(0.24), radius: 12, y: 4)

            if !nav.hasArrived, let next = nav.nextStepPreview {
                HStack(spacing: 8) {
                    Text("Berikutnya")
                        .font(AppFont.label(11))
                        .foregroundStyle(.white.opacity(0.7))
                    Image(systemName: next.symbolName)
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(AppColors.brandGreen)
                    Text(next.instruction)
                        .font(AppFont.labelBold(12))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Spacer()
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(Color(hex: 0x1F2937).opacity(0.94), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
        }
    }

    // MARK: - Bottom Control Sheet

    private var bottomControlSheet: some View {
        VStack(spacing: 12) {
            Capsule()
                .fill(AppColors.outline)
                .frame(width: 38, height: 4)

            if nav.isLoading && nav.route == nil {
                HStack(spacing: 12) {
                    ProgressView().tint(AppColors.brandGreen)
                    Text("Menghitung rute terbaik (\(nav.travelMode.label))...")
                        .font(AppFont.body(14))
                        .foregroundStyle(AppColors.ink)
                }
                .padding(.vertical, 10)
            } else if let err = nav.errorMessage, nav.route == nil {
                VStack(spacing: 10) {
                    Text(err)
                        .font(AppFont.caption(13))
                        .foregroundStyle(AppColors.alertRed)
                        .multilineTextAlignment(.center)

                    HStack(spacing: 10) {
                        Button {
                            nav.retryRoute()
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "arrow.clockwise")
                                Text("Coba Lagi")
                            }
                            .font(AppFont.labelBold(13))
                            .foregroundStyle(AppColors.ink)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(AppColors.surfaceElevated, in: Capsule())
                        }
                        .buttonStyle(.plain)

                        Button {
                            openExternalAppleMaps()
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "arrow.up.right.square")
                                Text("Apple Maps")
                            }
                            .font(AppFont.labelBold(13))
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(AppColors.brandGreen, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            } else if nav.route != nil {
                // Metrik Utama: Durasi · Jarak · ETA
                HStack(alignment: .center) {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            Text(nav.hasArrived ? "Tiba!" : RouteNavigationManager.formatDuration(nav.remainingSeconds))
                                .font(AppFont.display(24))
                                .foregroundStyle(AppColors.brandGreen)
                            Text("· \(RouteNavigationManager.formatDistance(nav.remainingMeters))")
                                .font(AppFont.title(16))
                                .foregroundStyle(AppColors.mutedInk)
                        }
                        Text(
                            nav.hasArrived
                            ? "Anda berada di sekitar \(destination.title)"
                            : "Tiba sekitar \(RouteNavigationManager.formatEtaClock(nav.remainingSeconds)) · \(destination.areaLabel)"
                        )
                        .font(AppFont.caption(12))
                        .foregroundStyle(AppColors.mutedInk)
                        .lineLimit(1)
                    }

                    Spacer(minLength: 8)

                    Button {
                        withAnimation(.spring(response: 0.3, dampingFraction: 0.85)) {
                            showStepsList.toggle()
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text("\(nav.steps.count) arah")
                                .font(AppFont.labelBold(12))
                            Image(systemName: showStepsList ? "chevron.down" : "chevron.up")
                                .font(.system(size: 11, weight: .bold))
                        }
                        .foregroundStyle(AppColors.ink)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(AppColors.surfaceElevated, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }

                // Expandable Daftar Langkah Belokan
                if showStepsList {
                    Divider()
                    ScrollView {
                        LazyVStack(spacing: 6) {
                            ForEach(nav.steps) { step in
                                let isCurrent = nav.isGuiding && step.id == nav.activeStepIndex
                                let isDone = nav.isGuiding && step.id < nav.activeStepIndex
                                Button {
                                    nav.followUser = false
                                    withAnimation {
                                        cameraPosition = .region(
                                            MKCoordinateRegion(
                                                center: step.coordinate,
                                                span: MKCoordinateSpan(latitudeDelta: 0.004, longitudeDelta: 0.004)
                                            )
                                        )
                                    }
                                } label: {
                                    HStack(spacing: 10) {
                                        ZStack {
                                            Circle()
                                                .fill(isCurrent ? AppColors.brandGreen : AppColors.surfaceElevated)
                                                .frame(width: 34, height: 34)
                                            Image(systemName: step.symbolName)
                                                .font(.system(size: 14, weight: .bold))
                                                .foregroundStyle(isCurrent ? .white : AppColors.ink)
                                        }
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(step.instruction)
                                                .font(isCurrent ? AppFont.labelBold(13) : AppFont.bodyMedium(13))
                                                .foregroundStyle(AppColors.ink)
                                                .multilineTextAlignment(.leading)
                                            if step.distanceMeters > 0 {
                                                Text(RouteNavigationManager.formatDistance(step.distanceMeters))
                                                    .font(AppFont.caption(11))
                                                    .foregroundStyle(AppColors.mutedInk)
                                            }
                                        }
                                        Spacer()
                                    }
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 6)
                                    .background(
                                        isCurrent ? AppColors.brandGreen.opacity(0.12) : Color.clear,
                                        in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    )
                                    .opacity(isDone ? 0.45 : 1.0)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .frame(maxHeight: 220)
                    Divider()
                }

                // CTA Mulai / Hentikan Pengarahan Live
                if nav.isGuiding {
                    Button {
                        nav.stopGuidance()
                        fitFullRoute()
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "xmark")
                            Text("Hentikan Pengarahan")
                        }
                        .font(AppFont.titleBold(15))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(AppColors.alertRed, in: Capsule())
                    }
                    .buttonStyle(.plain)
                } else {
                    Button {
                        showStepsList = false
                        nav.startGuidance()
                        recenterOnUser()
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "location.north.fill")
                            Text("Mulai Pengarahan")
                        }
                        .font(AppFont.titleBold(15))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(AppColors.brandGreen, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(.horizontal, 18)
        .padding(.top, 12)
        .padding(.bottom, 22)
        .background(
            AppColors.surface,
            in: RoundedRectangle(cornerRadius: 26, style: .continuous)
        )
        .shadow(color: .black.opacity(0.2), radius: 16, y: -4)
        .ignoresSafeArea(edges: .bottom)
    }

    // MARK: - Camera & External Map Helpers

    private func floatingMapButton(
        icon: String,
        foreground: Color,
        background: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(foreground)
                .frame(width: 44, height: 44)
                .background(background, in: Circle())
                .shadow(color: .black.opacity(0.18), radius: 6, y: 3)
        }
        .buttonStyle(.plain)
    }

    private func fitFullRoute() {
        nav.followUser = false
        if let rect = nav.route?.polyline.boundingMapRect {
            let padded = rect.insetBy(dx: -rect.size.width * 0.25, dy: -rect.size.height * 0.35)
            withAnimation(.easeInOut(duration: 0.45)) {
                cameraPosition = .rect(padded)
            }
        } else {
            withAnimation {
                cameraPosition = .region(
                    MKCoordinateRegion(
                        center: destination.coordinate,
                        span: MKCoordinateSpan(latitudeDelta: 0.02, longitudeDelta: 0.02)
                    )
                )
            }
        }
    }

    private func recenterOnUser() {
        guard let loc = nav.userLocation else {
            nav.retryRoute()
            return
        }
        nav.followUser = true
        withAnimation(.easeInOut(duration: 0.45)) {
            if nav.isGuiding {
                let heading = loc.course >= 0 ? loc.course : 0
                cameraPosition = .camera(
                    MapCamera(
                        centerCoordinate: loc.coordinate,
                        distance: 450,
                        heading: heading,
                        pitch: 45
                    )
                )
            } else {
                cameraPosition = .region(
                    MKCoordinateRegion(
                        center: loc.coordinate,
                        span: MKCoordinateSpan(latitudeDelta: 0.008, longitudeDelta: 0.008)
                    )
                )
            }
        }
    }

    private func openExternalAppleMaps() {
        let mapItem = MKMapItem(placemark: MKPlacemark(coordinate: destination.coordinate))
        mapItem.name = destination.title
        let mode = nav.travelMode == .walking
            ? MKLaunchOptionsDirectionsModeWalking
            : MKLaunchOptionsDirectionsModeDriving
        mapItem.openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: mode])
    }
}
