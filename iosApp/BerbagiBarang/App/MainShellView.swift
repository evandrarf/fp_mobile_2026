import SwiftUI

enum MainTab: Int, CaseIterable {
    case home, map, donate, search, profile

    var icon: String {
        switch self {
        case .home: return "house"
        case .map: return "map"
        case .donate: return "plus.circle"
        case .search: return "photo.badge.magnifyingglass"
        case .profile: return "person"
        }
    }

    var selectedIcon: String {
        switch self {
        case .home: return "house.fill"
        case .map: return "map.fill"
        case .donate: return "plus.circle.fill"
        case .search: return "photo.badge.magnifyingglass"
        case .profile: return "person.fill"
        }
    }
}

enum AppRoute: Hashable {
    case itemDetail(String)
    case chatList
    case chatRoom(String)
}

struct MainShellView: View {
    let userId: String

    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var notificationService = NotificationService.shared
    @State private var selectedTab: MainTab = .home
    @State private var path: [AppRoute] = []

    var body: some View {
        ZStack(alignment: .top) {
            NavigationStack(path: $path) {
                ZStack(alignment: .bottom) {
                    Group {
                        switch selectedTab {
                        case .home:
                            HomeView(
                                onItemClick: { path.append(.itemDetail($0)) },
                                onChatClick: { path.append(.chatList) },
                                onOpenMap: { selectedTab = .map }
                            )
                        case .map:
                            MapView(onItemClick: { path.append(.itemDetail($0)) })
                        case .donate:
                            DonateView()
                        case .search:
                            VisualSearchView(onItemClick: { path.append(.itemDetail($0)) })
                        case .profile:
                            ProfileView(
                                onOpenChats: { path.append(.chatList) },
                                onItemClick: { path.append(.itemDetail($0)) }
                            )
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)

                    // Signature Floating Pill Bottom Navigation Bar (Dribbble + Dark Mode)
                    HStack {
                        ForEach(MainTab.allCases, id: \.self) { tab in
                            let isSelected = selectedTab == tab
                            Button {
                                withAnimation(.spring(response: 0.28, dampingFraction: 0.8)) {
                                    selectedTab = tab
                                }
                            } label: {
                                ZStack {
                                    Circle()
                                        .fill(isSelected ? AppColors.primaryButton : Color.clear)
                                        .frame(width: 48, height: 48)
                                    Image(systemName: isSelected ? tab.selectedIcon : tab.icon)
                                        .font(.system(size: 20, weight: .regular))
                                        .foregroundStyle(isSelected ? AppColors.onPrimaryButton : AppColors.ink)
                                }
                            }
                            .buttonStyle(.plain)
                            if tab != MainTab.allCases.last {
                                Spacer()
                            }
                        }
                    }
                    .padding(.horizontal, 8)
                    .frame(height: 64)
                    .background(AppColors.surface, in: Capsule())
                    .overlay(Capsule().stroke(AppColors.hairline.opacity(0.75), lineWidth: 1))
                    .shadow(color: .black.opacity(0.14), radius: 14, y: 6)
                    .padding(.horizontal, 24)
                    .padding(.bottom, 10)
                }
                .navigationDestination(for: AppRoute.self) { route in
                    switch route {
                    case .itemDetail(let itemId):
                        ItemDetailView(
                            itemId: itemId,
                            onOpenChatRoom: { path.append(.chatRoom($0)) },
                            onOpenChatList: { path.append(.chatList) }
                        )
                    case .chatList:
                        ChatListView(onRoomClick: { path.append(.chatRoom($0)) })
                    case .chatRoom(let roomId):
                        ChatRoomView(roomId: roomId)
                    }
                }
            }

            // In-App Top Notification Banner (tetap muncul walau iPhone sedang mode Fokus / DND)
            if let banner = notificationService.inAppBanner {
                Button {
                    let link = banner.deepLink
                    notificationService.dismissBanner()
                    openDeepLink(link)
                } label: {
                    HStack(spacing: 12) {
                        ZStack {
                            Circle()
                                .fill(AppColors.brandGreen)
                                .frame(width: 36, height: 36)
                            Image(systemName: banner.systemImage)
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(.white)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(banner.title)
                                .font(AppFont.labelBold(13))
                                .foregroundStyle(AppColors.ink)
                                .lineLimit(1)
                            Text(banner.body)
                                .font(AppFont.caption(12))
                                .foregroundStyle(AppColors.mutedInk)
                                .lineLimit(2)
                        }
                        Spacer(minLength: 4)
                        Button {
                            notificationService.dismissBanner()
                        } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 11, weight: .bold))
                                .foregroundStyle(AppColors.mutedInk)
                                .padding(6)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))
                    .shadow(color: .black.opacity(0.18), radius: 14, y: 6)
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
                }
                .buttonStyle(.plain)
                .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .animation(.spring(response: 0.32, dampingFraction: 0.85), value: notificationService.inAppBanner)
        .onAppear {
            notificationService.requestPermission()
            notificationService.startListening(userId: userId)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                notificationService.onAppBecameActive(userId: userId)
            }
        }
        .onChange(of: notificationService.pendingDeepLink) { _, link in
            guard let link else { return }
            notificationService.pendingDeepLink = nil
            openDeepLink(link)
        }
    }

    private func openDeepLink(_ link: AppDeepLink) {
        switch link {
        case .itemDetail(let id):
            path.append(.itemDetail(id))
        case .chatRoom(let roomId):
            path.append(.chatRoom(roomId))
        }
    }
}
