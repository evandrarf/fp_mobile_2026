import Foundation
import Supabase
import UserNotifications

enum AppDeepLink: Equatable, Hashable {
    case itemDetail(String)
    case chatRoom(String)
}

/// Mengelola izin notifikasi iOS, deep-link tap notifikasi, dan Supabase Realtime WebSocket
/// untuk memicu notifikasi lokal pada 5 event penting (chat, klaim, serah terima, pembatalan, wishlist).
@MainActor
final class NotificationService: NSObject, ObservableObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationService()

    @Published var pendingDeepLink: AppDeepLink?
    var activeChatRoomId: String?

    private var realtimeTask: Task<Void, Never>?
    private var activeChannel: RealtimeChannelV2?
    private var listeningUserId: String?

    private override init() {
        super.init()
        UNUserNotificationCenter.current().delegate = self
    }

    func requestPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
    }

    func startListening(userId: String) {
        if listeningUserId == userId, realtimeTask != nil { return }
        stopListening()
        listeningUserId = userId

        realtimeTask = Task { [weak self] in
            guard let self else { return }
            let channel = SupabaseManager.client.realtimeV2.channel("ios_notifications_\(userId)")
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

            await channel.subscribe()

            await withTaskGroup(of: Void.self) { group in
                group.addTask {
                    for await action in chatInserts {
                        if let msg = try? action.decodeRecord(as: ChatMessage.self, decoder: JSONDecoder()) {
                            await self.handleIncomingChat(currentUid: userId, message: msg)
                        }
                    }
                }
                group.addTask {
                    for await action in itemUpdates {
                        let newItem = try? action.decodeRecord(as: Item.self, decoder: JSONDecoder())
                        let oldItem = try? action.decodeOldRecord(as: Item.self, decoder: JSONDecoder())
                        if let newItem {
                            await self.handleItemUpdate(currentUid: userId, oldItem: oldItem, newItem: newItem)
                        }
                    }
                }
                group.addTask {
                    for await action in itemInserts {
                        if let newItem = try? action.decodeRecord(as: Item.self, decoder: JSONDecoder()) {
                            await self.handleNewItem(currentUid: userId, newItem: newItem)
                        }
                    }
                }
            }
        }
    }

    func stopListening() {
        listeningUserId = nil
        realtimeTask?.cancel()
        realtimeTask = nil
        let ch = activeChannel
        activeChannel = nil
        if let ch {
            Task { await SupabaseManager.client.realtimeV2.removeChannel(ch) }
        }
    }

    // MARK: - Event Handlers

    private func handleIncomingChat(currentUid: String, message: ChatMessage) async {
        guard message.senderId != currentUid else { return }
        guard activeChatRoomId != message.roomId else { return }
        guard let room = try? await ChatRepository.fetchRoomById(message.roomId) else { return }

        let fallback = (room.donorId == message.senderId ? room.donorName : room.requesterName) ?? "Pesan Baru"
        let sender = (message.senderName?.isEmpty == false ? message.senderName! : fallback)

        let cleanContent = message.content.trimmingCharacters(in: .whitespacesAndNewlines)
        let bodyText: String
        if let img = message.imageUrl, !img.isEmpty {
            bodyText = cleanContent.isEmpty ? "📷 Mengirim foto" : "📷 \(cleanContent)"
        } else {
            bodyText = cleanContent
        }

        postLocalNotification(
            id: "chat_\(message.roomId)_\(message.id)",
            title: "\(sender) · \(room.itemTitle)",
            body: bodyText,
            userInfo: ["type": "chat", "room_id": message.roomId]
        )
    }

    private func handleItemUpdate(currentUid: String, oldItem: Item?, newItem: Item) async {
        let wasPending = oldItem?.isPendingConfirmation ?? false
        let wasDonated = oldItem?.isDonated ?? false

        if newItem.donorId == currentUid && newItem.isPendingConfirmation && !wasPending {
            let claimer = (newItem.claimedByName?.isEmpty == false ? newItem.claimedByName! : "Seseorang")
            postLocalNotification(
                id: "claim_req_\(newItem.id)",
                title: "Pengajuan Klaim Baru",
                body: "\(claimer) mengajukan klaim untuk \"\(newItem.title)\". Ketuk untuk konfirmasi serah terima.",
                userInfo: ["type": "item", "item_id": newItem.id]
            )
            return
        }

        if newItem.claimedBy == currentUid && newItem.isDonated && !wasDonated {
            postLocalNotification(
                id: "handover_\(newItem.id)",
                title: "Donasi Berhasil Diterima!",
                body: "Pendonasi telah mengonfirmasi serah terima \"\(newItem.title)\". Selamat menikmati barangnya!",
                userInfo: ["type": "item", "item_id": newItem.id]
            )
            return
        }

        if wasPending && newItem.isAvailable {
            if oldItem?.claimedBy == currentUid {
                postLocalNotification(
                    id: "claim_cancel_\(newItem.id)",
                    title: "Klaim Dibatalkan",
                    body: "Pengajuan klaim untuk \"\(newItem.title)\" dibatalkan oleh pendonasi.",
                    userInfo: ["type": "item", "item_id": newItem.id]
                )
            } else if newItem.donorId == currentUid {
                postLocalNotification(
                    id: "claim_cancel_\(newItem.id)",
                    title: "Klaim Dibatalkan",
                    body: "Penerima membatalkan pengajuan klaim untuk \"\(newItem.title)\". Barang kembali tersedia.",
                    userInfo: ["type": "item", "item_id": newItem.id]
                )
            }
        }
    }

    private func handleNewItem(currentUid: String, newItem: Item) async {
        guard newItem.donorId != currentUid && newItem.isAvailable else { return }
        guard let matches = try? await VisualSearchRepository.fetchWishlistMatches(
            matchThreshold: 0.72,
            maxPerWishlist: 3,
            excludeOwnItems: true
        ) else { return }

        if let hit = matches.first(where: { $0.itemId == newItem.id }) {
            postLocalNotification(
                id: "wishlist_\(newItem.id)_\(hit.wishlistId)",
                title: "Barang Wishlist Tersedia!",
                body: "\"\(newItem.title)\" (\(hit.similarityPercent)% cocok) sesuai dengan wishlist \"\(hit.wishlistTitle)\" kamu.",
                userInfo: ["type": "item", "item_id": newItem.id]
            )
        }
    }

    private func postLocalNotification(id: String, title: String, body: String, userInfo: [String: String]) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.userInfo = userInfo

        let request = UNNotificationRequest(identifier: id, content: content, trigger: nil)
        UNUserNotificationCenter.current().add(request)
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
