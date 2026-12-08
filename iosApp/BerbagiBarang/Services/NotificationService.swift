import Foundation
import Supabase
import UIKit
import UserNotifications

enum AppDeepLink: Equatable, Hashable {
    case itemDetail(String)
    case chatRoom(String)
}

struct InAppNotificationBanner: Identifiable, Equatable {
    let id: String
    let title: String
    let body: String
    let systemImage: String
    let deepLink: AppDeepLink
}

/// Mengelola izin notifikasi iOS, deep-link tap notifikasi, banner in-app,
/// Supabase Realtime WebSocket (dengan auth JWT eksplisit), serta polling fallback 6 detik
/// agar notifikasi tetap masuk andal di iOS (termasuk saat Focus/DND aktif).
@MainActor
final class NotificationService: NSObject, ObservableObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationService()

    @Published var pendingDeepLink: AppDeepLink?
    @Published var inAppBanner: InAppNotificationBanner?
    var activeChatRoomId: String?

    private var realtimeTask: Task<Void, Never>?
    private var pollingTask: Task<Void, Never>?
    private var bannerDismissTask: Task<Void, Never>?
    private var activeChannel: RealtimeChannelV2?
    private var listeningUserId: String?

    private var notifiedEventKeys: Set<String> = []
    private var knownUnreadMessageIds: Set<String> = []
    private var knownItemStates: [String: Item] = [:]
    private var hasSeededPollingBaseline = false

    private override init() {
        super.init()
        UNUserNotificationCenter.current().delegate = self
    }

    func requestPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
    }

    func onAppBecameActive(userId: String) {
        let uid = userId.lowercased()
        if listeningUserId != uid || realtimeTask == nil || realtimeTask?.isCancelled == true {
            startListening(userId: uid)
        } else {
            // Segarkan koneksi & cek event yang mungkin terlewat saat app sempat di background
            Task { await pollMissedEvents(currentUid: uid) }
        }
    }

    func startListening(userId: String) {
        let uid = userId.lowercased()
        if listeningUserId == uid, realtimeTask != nil, !(realtimeTask?.isCancelled ?? true) {
            return
        }
        stopListening()
        listeningUserId = uid
        hasSeededPollingBaseline = false
        knownUnreadMessageIds.removeAll()
        knownItemStates.removeAll()

        // 1. Realtime WebSocket Listener (dengan JWT auth eksplisit)
        realtimeTask = Task { [weak self] in
            guard let self else { return }
            if let session = try? await SupabaseManager.client.auth.session {
                await SupabaseManager.client.realtimeV2.setAuth(session.accessToken)
            }

            let channel = SupabaseManager.client.realtimeV2.channel("ios_notifications_\(uid)_\(Int(Date().timeIntervalSince1970))")
            self.activeChannel = channel

            let chatInserts = channel.postgresChange(
                InsertAction.self,
                schema: "public",
                table: "chat_messages"
            )
            let itemUpdates = channel.postgresChange(
                UpdateAction.self,
                schema: "public",
                table: "items"
            )
            let itemInserts = channel.postgresChange(
                InsertAction.self,
                schema: "public",
                table: "items"
            )

            do {
                try await channel.subscribeWithError()
            } catch {
                // Fallback polling akan tetap menangani notifikasi dengan andal
                return
            }

            await withTaskGroup(of: Void.self) { group in
                group.addTask {
                    for await action in chatInserts {
                        if let msg = try? action.decodeRecord(as: ChatMessage.self, decoder: JSONDecoder()) {
                            await self.handleIncomingChat(currentUid: uid, message: msg)
                        }
                    }
                }
                group.addTask {
                    for await action in itemUpdates {
                        let newItem = try? action.decodeRecord(as: Item.self, decoder: JSONDecoder())
                        let oldItem = try? action.decodeOldRecord(as: Item.self, decoder: JSONDecoder())
                        if let newItem {
                            await self.handleItemUpdate(currentUid: uid, oldItem: oldItem, newItem: newItem)
                        }
                    }
                }
                group.addTask {
                    for await action in itemInserts {
                        if let newItem = try? action.decodeRecord(as: Item.self, decoder: JSONDecoder()) {
                            await self.handleNewItem(currentUid: uid, newItem: newItem)
                        }
                    }
                }
            }
        }

        // 2. Polling Fallback setiap 6 detik (jaring pengaman jika WebSocket sempat putus)
        pollingTask = Task { [weak self] in
            guard let self else { return }
            await self.seedPollingBaseline(currentUid: uid)
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 6_000_000_000)
                if Task.isCancelled { break }
                await self.pollMissedEvents(currentUid: uid)
            }
        }
    }

    func stopListening() {
        listeningUserId = nil
        realtimeTask?.cancel()
        realtimeTask = nil
        pollingTask?.cancel()
        pollingTask = nil
        bannerDismissTask?.cancel()
        bannerDismissTask = nil
        inAppBanner = nil
        let ch = activeChannel
        activeChannel = nil
        if let ch {
            Task { await SupabaseManager.client.realtimeV2.removeChannel(ch) }
        }
    }

    func dismissBanner() {
        bannerDismissTask?.cancel()
        inAppBanner = nil
    }

    // MARK: - Polling Safety Net

    private func seedPollingBaseline(currentUid: String) async {
        if let unreadMsgs = try? await fetchUnreadMessages(currentUid: currentUid) {
            knownUnreadMessageIds = Set(unreadMsgs.map(\.id))
        }
        if let allItems = try? await ItemRepository.fetchItems() {
            knownItemStates = Dictionary(uniqueKeysWithValues: allItems.map { ($0.id, $0) })
        }
        hasSeededPollingBaseline = true
    }

    private func pollMissedEvents(currentUid: String) async {
        guard hasSeededPollingBaseline else {
            await seedPollingBaseline(currentUid: currentUid)
            return
        }

        // Cek pesan baru belum dibaca
        if let unreadMsgs = try? await fetchUnreadMessages(currentUid: currentUid) {
            for msg in unreadMsgs where !knownUnreadMessageIds.contains(msg.id) {
                knownUnreadMessageIds.insert(msg.id)
                await handleIncomingChat(currentUid: currentUid, message: msg)
            }
        }

        // Cek perubahan status klaim / serah terima / item baru
        if let latestItems = try? await ItemRepository.fetchItems() {
            for item in latestItems {
                if let oldItem = knownItemStates[item.id] {
                    let changed = oldItem.status != item.status ||
                        oldItem.claimedBy != item.claimedBy ||
                        oldItem.recipientConfirmed != item.recipientConfirmed ||
                        oldItem.donorConfirmed != item.donorConfirmed
                    if changed {
                        knownItemStates[item.id] = item
                        await handleItemUpdate(currentUid: currentUid, oldItem: oldItem, newItem: item)
                    }
                } else {
                    knownItemStates[item.id] = item
                    await handleNewItem(currentUid: currentUid, newItem: item)
                }
            }
        }
    }

    private func fetchUnreadMessages(currentUid: String) async throws -> [ChatMessage] {
        try await SupabaseManager.client
            .from("chat_messages")
            .select()
            .neq("sender_id", value: currentUid)
            .eq("is_read", value: false)
            .order("created_at", ascending: false)
            .limit(20)
            .execute()
            .value
    }

    // MARK: - Event Handlers

    private func handleIncomingChat(currentUid: String, message: ChatMessage) async {
        knownUnreadMessageIds.insert(message.id)
        guard message.senderId.lowercased() != currentUid else { return }
        guard activeChatRoomId != message.roomId else { return }
        guard let room = try? await ChatRepository.fetchRoomById(message.roomId) else { return }

        let fallback = (room.donorId.lowercased() == message.senderId.lowercased() ? room.donorName : room.requesterName) ?? "Pesan Baru"
        let sender = (message.senderName?.isEmpty == false ? message.senderName! : fallback)

        let cleanContent = message.content.trimmingCharacters(in: .whitespacesAndNewlines)
        let bodyText: String
        if let audio = message.audioUrl, !audio.isEmpty {
            bodyText = "🎤 Mengirim pesan suara"
        } else if let img = message.imageUrl, !img.isEmpty {
            bodyText = cleanContent.isEmpty ? "📷 Mengirim foto" : "📷 \(cleanContent)"
        } else {
            bodyText = cleanContent
        }
        guard !bodyText.isEmpty else { return }

        deliverNotification(
            dedupeKey: "chat_\(message.id)",
            title: "\(sender) · \(room.itemTitle)",
            body: bodyText,
            systemImage: "bubble.left.fill",
            deepLink: .chatRoom(message.roomId),
            userInfo: ["type": "chat", "room_id": message.roomId]
        )
    }

    private func handleItemUpdate(currentUid: String, oldItem: Item?, newItem: Item) async {
        knownItemStates[newItem.id] = newItem
        let wasPending = oldItem?.isPendingConfirmation ?? false
        let wasDonated = oldItem?.isDonated ?? false

        if newItem.donorId.lowercased() == currentUid && newItem.isPendingConfirmation && !wasPending {
            let claimer = (newItem.claimedByName?.isEmpty == false ? newItem.claimedByName! : "Seseorang")
            deliverNotification(
                dedupeKey: "claim_req_\(newItem.id)_\(newItem.claimedBy ?? "")",
                title: "Pengajuan Klaim Baru",
                body: "\(claimer) mengajukan klaim untuk \"\(newItem.title)\". Ketuk untuk konfirmasi serah terima.",
                systemImage: "checkmark.shield.fill",
                deepLink: .itemDetail(newItem.id),
                userInfo: ["type": "item", "item_id": newItem.id]
            )
            return
        }

        if newItem.claimedBy?.lowercased() == currentUid && newItem.isDonated && !wasDonated {
            deliverNotification(
                dedupeKey: "handover_\(newItem.id)",
                title: "Donasi Berhasil Diterima!",
                body: "Pendonasi telah mengonfirmasi serah terima \"\(newItem.title)\". Selamat menikmati barangnya!",
                systemImage: "gift.fill",
                deepLink: .itemDetail(newItem.id),
                userInfo: ["type": "item", "item_id": newItem.id]
            )
            return
        }

        if wasPending && newItem.isAvailable {
            if oldItem?.claimedBy?.lowercased() == currentUid {
                deliverNotification(
                    dedupeKey: "claim_cancel_rec_\(newItem.id)_\(Int(Date().timeIntervalSince1970 / 10))",
                    title: "Klaim Dibatalkan",
                    body: "Pengajuan klaim untuk \"\(newItem.title)\" dibatalkan oleh pendonasi.",
                    systemImage: "xmark.circle.fill",
                    deepLink: .itemDetail(newItem.id),
                    userInfo: ["type": "item", "item_id": newItem.id]
                )
            } else if newItem.donorId.lowercased() == currentUid {
                deliverNotification(
                    dedupeKey: "claim_cancel_don_\(newItem.id)_\(Int(Date().timeIntervalSince1970 / 10))",
                    title: "Klaim Dibatalkan",
                    body: "Penerima membatalkan pengajuan klaim untuk \"\(newItem.title)\". Barang kembali tersedia.",
                    systemImage: "xmark.circle.fill",
                    deepLink: .itemDetail(newItem.id),
                    userInfo: ["type": "item", "item_id": newItem.id]
                )
            }
        }
    }

    private func handleNewItem(currentUid: String, newItem: Item) async {
        knownItemStates[newItem.id] = newItem
        guard newItem.donorId.lowercased() != currentUid && newItem.isAvailable else { return }
        guard let matches = try? await VisualSearchRepository.fetchWishlistMatches(
            matchThreshold: 0.72,
            maxPerWishlist: 3,
            excludeOwnItems: true
        ) else { return }

        if let hit = matches.first(where: { $0.itemId == newItem.id }) {
            deliverNotification(
                dedupeKey: "wishlist_\(newItem.id)_\(hit.wishlistId)",
                title: "Barang Wishlist Tersedia!",
                body: "\"\(newItem.title)\" (\(hit.similarityPercent)% cocok) sesuai dengan wishlist \"\(hit.wishlistTitle)\" kamu.",
                systemImage: "heart.fill",
                deepLink: .itemDetail(newItem.id),
                userInfo: ["type": "item", "item_id": newItem.id]
            )
        }
    }

    private func deliverNotification(
        dedupeKey: String,
        title: String,
        body: String,
        systemImage: String,
        deepLink: AppDeepLink,
        userInfo: [String: String]
    ) {
        guard !notifiedEventKeys.contains(dedupeKey) else { return }
        notifiedEventKeys.insert(dedupeKey)
        if notifiedEventKeys.count > 200 {
            notifiedEventKeys.removeAll()
            notifiedEventKeys.insert(dedupeKey)
        }

        // 1. Kirim notifikasi sistem iOS (UNUserNotificationCenter)
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.userInfo = userInfo
        let request = UNNotificationRequest(identifier: dedupeKey, content: content, trigger: nil)
        UNUserNotificationCenter.current().add(request)

        // 2. Tampilkan juga banner in-app elegan (tetap terlihat walaupun iPhone sedang mode Fokus/DND)
        let generator = UINotificationFeedbackGenerator()
        generator.notificationOccurred(.success)
        inAppBanner = InAppNotificationBanner(
            id: dedupeKey,
            title: title,
            body: body,
            systemImage: systemImage,
            deepLink: deepLink
        )
        bannerDismissTask?.cancel()
        bannerDismissTask = Task {
            try? await Task.sleep(nanoseconds: 4_500_000_000)
            if !Task.isCancelled {
                self.inAppBanner = nil
            }
        }
    }

    // MARK: - UNUserNotificationCenterDelegate

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .sound, .list]
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        let info = response.notification.request.content.userInfo
        let type = info["type"] as? String
        let roomId = info["room_id"] as? String
        let itemId = info["item_id"] as? String

        await MainActor.run {
            if type == "chat", let roomId, !roomId.isEmpty {
                self.pendingDeepLink = .chatRoom(roomId)
            } else if let itemId, !itemId.isEmpty {
                self.pendingDeepLink = .itemDetail(itemId)
            }
        }
    }
}
