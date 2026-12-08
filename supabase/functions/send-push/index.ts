import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

interface WebhookPayload {
  type: "INSERT" | "UPDATE" | "DELETE";
  table: string;
  actor_id?: string | null;
  record?: Record<string, unknown> | null;
  old_record?: Record<string, unknown> | null;
}

interface PushMessage {
  userId: string;
  type: "chat" | "claim_requested" | "handover_confirmed" | "claim_cancelled" | "wishlist_match";
  channel: "berbagibarang_chat" | "berbagibarang_donations";
  title: string;
  body: string;
  route: string;
  tag: string;
  dedupeKey: string;
  roomId?: string;
  itemId?: string;
}

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const WEBHOOK_SECRET = Deno.env.get("WEBHOOK_SECRET") ?? "";

let cachedToken: { accessToken: string; expiresAt: number } | null = null;

function parseServiceAccount(): ServiceAccount {
  const raw = (Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON") ?? "").trim();
  if (!raw) {
    throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON secret is not set.");
  }
  const decoded = raw.startsWith("{") ? raw : atob(raw);
  return JSON.parse(decoded) as ServiceAccount;
}

function base64UrlEncode(input: Uint8Array | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const cleaned = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(cleaned);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function getGoogleAccessToken(sa: ServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (cachedToken && cachedToken.expiresAt - 60 > now) {
    return cachedToken.accessToken;
  }

  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claimSet = base64UrlEncode(
    JSON.stringify({
      iss: sa.client_email,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    }),
  );
  const unsignedJwt = `${header}.${claimSet}`;

  const cryptoKey = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );

  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    new TextEncoder().encode(unsignedJwt),
  );
  const signedJwt = `${unsignedJwt}.${base64UrlEncode(new Uint8Array(signature))}`;

  const tokenRes = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: signedJwt,
    }),
  });

  if (!tokenRes.ok) {
    const errText = await tokenRes.text();
    throw new Error(`Google OAuth token exchange failed: ${tokenRes.status} ${errText}`);
  }

  const tokenJson = (await tokenRes.json()) as { access_token: string; expires_in?: number };
  cachedToken = {
    accessToken: tokenJson.access_token,
    expiresAt: now + (tokenJson.expires_in ?? 3500),
  };
  return tokenJson.access_token;
}

function javaStringHash(str: string): number {
  let hash = 0;
  for (let i = 0; i < str.length; i++) {
    hash = (Math.imul(31, hash) + str.charCodeAt(i)) | 0;
  }
  return hash;
}

function isDonated(rec?: Record<string, unknown> | null): boolean {
  const status = String(rec?.status ?? "").toLowerCase();
  return status === "sudah_didonasikan" || status === "didonasikan";
}

function isPending(rec?: Record<string, unknown> | null): boolean {
  if (!rec || isDonated(rec)) return false;
  const status = String(rec.status ?? "").toLowerCase();
  return (
    status === "menunggu_konfirmasi" ||
    (Boolean(rec.claimed_by) && Boolean(rec.recipient_confirmed) && !Boolean(rec.donor_confirmed))
  );
}

function isAvailable(rec?: Record<string, unknown> | null): boolean {
  return Boolean(rec) && !isDonated(rec) && !isPending(rec);
}

async function sendFcmToUser(
  supabase: ReturnType<typeof createClient>,
  sa: ServiceAccount,
  accessToken: string,
  msg: PushMessage,
) {
  const { data: rows, error } = await supabase
    .from("user_fcm_tokens")
    .select("token")
    .eq("user_id", msg.userId);

  if (error || !rows || rows.length === 0) return { sent: 0, removed: 0 };

  let sent = 0;
  const staleTokens: string[] = [];

  for (const row of rows as Array<{ token: string }>) {
    const fcmPayload = {
      message: {
        token: row.token,
        notification: {
          title: msg.title,
          body: msg.body,
        },
        data: {
          type: msg.type,
          channel: msg.channel,
          title: msg.title,
          body: msg.body,
          route: msg.route,
          dedupe_key: msg.dedupeKey,
          ...(msg.roomId ? { room_id: msg.roomId } : {}),
          ...(msg.itemId ? { item_id: msg.itemId } : {}),
        },
        android: {
          priority: "HIGH",
          notification: {
            channel_id: msg.channel,
            icon: "ic_stat_berbagi",
            color: "#24A841",
            tag: msg.tag,
          },
        },
      },
    };

    const res = await fetch(
      `https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify(fcmPayload),
      },
    );

    if (res.ok) {
      sent += 1;
    } else {
      const errBody = await res.text();
      if (errBody.includes("UNREGISTERED") || errBody.includes("INVALID_ARGUMENT")) {
        staleTokens.push(row.token);
      } else {
        console.error("FCM send error:", res.status, errBody);
      }
    }
  }

  if (staleTokens.length > 0) {
    await supabase.from("user_fcm_tokens").delete().in("token", staleTokens);
  }

  return { sent, removed: staleTokens.length };
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") {
    return new Response("Method Not Allowed", { status: 405 });
  }

  if (WEBHOOK_SECRET) {
    const incomingSecret = req.headers.get("x-webhook-secret") ?? "";
    if (incomingSecret !== WEBHOOK_SECRET) {
      return new Response("Unauthorized", { status: 401 });
    }
  }

  try {
    const payload = (await req.json()) as WebhookPayload;
    const record = payload.record ?? null;
    const oldRecord = payload.old_record ?? null;
    if (!record) {
      return Response.json({ ok: true, skipped: "no_record" });
    }

    const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, {
      auth: { persistSession: false },
    });

    const notifications: PushMessage[] = [];

    // 1. Pesan Chat Baru (teks dan/atau foto)
    if (payload.table === "chat_messages" && payload.type === "INSERT") {
      const roomId = String(record.room_id ?? "");
      const senderId = String(record.sender_id ?? "");
      const content = String(record.content ?? "").trim();
      const imageUrl = String(record.image_url ?? "").trim();
      const audioUrl = String(record.audio_url ?? "").trim();
      const displayBody = audioUrl
        ? "🎤 Mengirim pesan suara"
        : imageUrl
          ? (content ? `📷 ${content}` : "📷 Mengirim foto")
          : content;

      if (roomId && senderId && displayBody) {
        const { data: room } = await supabase
          .from("chat_rooms")
          .select("donor_id, requester_id, donor_name, requester_name, item_title")
          .eq("id", roomId)
          .maybeSingle();

        if (room) {
          const recipientId = room.donor_id === senderId ? room.requester_id : room.donor_id;
          const senderName =
            String(record.sender_name ?? "").trim() ||
            (room.donor_id === senderId ? room.donor_name : room.requester_name) ||
            "Pesan Baru";
          const itemTitle = String(room.item_title ?? "Barang Donasi");

          if (recipientId && recipientId !== senderId) {
            notifications.push({
              userId: recipientId,
              type: "chat",
              channel: "berbagibarang_chat",
              title: `${senderName} · ${itemTitle}`,
              body: displayBody,
              route: `chat_room/${roomId}`,
              tag: `chat_${roomId}`,
              dedupeKey: `chat_${roomId}_${javaStringHash(displayBody)}`,
              roomId,
            });
          }
        }
      }
    }

    // 2. Perubahan Status Klaim 2 Sisi pada Items
    if (payload.table === "items" && payload.type === "UPDATE") {
      const itemId = String(record.id ?? "");
      const itemTitle = String(record.title ?? "Barang Donasi");
      const donorId = String(record.donor_id ?? "");
      const claimedBy = record.claimed_by ? String(record.claimed_by) : null;
      const oldClaimedBy = oldRecord?.claimed_by ? String(oldRecord.claimed_by) : null;
      const actorId = payload.actor_id ? String(payload.actor_id) : null;

      const wasPending = isPending(oldRecord);
      const nowPending = isPending(record);
      const wasDonated = isDonated(oldRecord);
      const nowDonated = isDonated(record);
      const nowAvailable = isAvailable(record);

      if (nowPending && !wasPending && donorId && donorId !== actorId) {
        const claimer = String(record.claimed_by_name ?? "").trim() || "Seseorang";
        notifications.push({
          userId: donorId,
          type: "claim_requested",
          channel: "berbagibarang_donations",
          title: "Pengajuan Klaim Baru",
          body: `${claimer} mengajukan klaim untuk "${itemTitle}". Ketuk untuk konfirmasi serah terima.`,
          route: `item_detail/${itemId}`,
          tag: `claim_req_${itemId}`,
          dedupeKey: `claim_req_${itemId}`,
          itemId,
        });
      } else if (nowDonated && !wasDonated && claimedBy && claimedBy !== actorId) {
        notifications.push({
          userId: claimedBy,
          type: "handover_confirmed",
          channel: "berbagibarang_donations",
          title: "Donasi Berhasil Diterima!",
          body: `Pendonasi telah mengonfirmasi serah terima "${itemTitle}". Selamat menikmati barangnya!`,
          route: `item_detail/${itemId}`,
          tag: `handover_${itemId}`,
          dedupeKey: `handover_${itemId}`,
          itemId,
        });
      } else if (wasPending && nowAvailable) {
        if (oldClaimedBy && oldClaimedBy !== actorId) {
          notifications.push({
            userId: oldClaimedBy,
            type: "claim_cancelled",
            channel: "berbagibarang_donations",
            title: "Klaim Dibatalkan",
            body: `Pengajuan klaim untuk "${itemTitle}" dibatalkan oleh pendonasi.`,
            route: `item_detail/${itemId}`,
            tag: `claim_cancel_${itemId}`,
            dedupeKey: `claim_cancel_${itemId}`,
            itemId,
          });
        }
        if (donorId && donorId !== actorId) {
          notifications.push({
            userId: donorId,
            type: "claim_cancelled",
            channel: "berbagibarang_donations",
            title: "Klaim Dibatalkan",
            body: `Penerima membatalkan pengajuan klaim untuk "${itemTitle}". Barang kembali tersedia.`,
            route: `item_detail/${itemId}`,
            tag: `claim_cancel_${itemId}`,
            dedupeKey: `claim_cancel_${itemId}`,
            itemId,
          });
        }
      }
    }

    // 3. Donasi Baru Cocok dengan Smart Wishlist
    if (payload.table === "items" && payload.type === "INSERT") {
      const itemId = String(record.id ?? "");
      const itemTitle = String(record.title ?? "Barang Donasi");
      if (itemId && isAvailable(record)) {
        const { data: matches } = await supabase.rpc("get_matching_wishlists_for_item", {
          p_item_id: itemId,
          p_match_threshold: 0.72,
        });

        for (const m of (matches ?? []) as Array<{
          user_id: string;
          wishlist_title: string;
          similarity: number;
        }>) {
          const pct = Math.min(100, Math.max(0, Math.round(m.similarity * 100)));
          notifications.push({
            userId: m.user_id,
            type: "wishlist_match",
            channel: "berbagibarang_donations",
            title: "Barang Wishlist Tersedia!",
            body: `"${itemTitle}" (${pct}% cocok) sesuai dengan wishlist "${m.wishlist_title}" kamu.`,
            route: `item_detail/${itemId}`,
            tag: `wishlist_${itemId}`,
            dedupeKey: `wishlist_${itemId}_${m.wishlist_title}`,
            itemId,
          });
        }
      }
    }

    if (notifications.length === 0) {
      return Response.json({ ok: true, sent: 0 });
    }

    const sa = parseServiceAccount();
    const accessToken = await getGoogleAccessToken(sa);

    let totalSent = 0;
    let totalRemoved = 0;
    for (const n of notifications) {
      const res = await sendFcmToUser(supabase, sa, accessToken, n);
      totalSent += res.sent;
      totalRemoved += res.removed;
    }

    return Response.json({ ok: true, sent: totalSent, removedStaleTokens: totalRemoved });
  } catch (err) {
    console.error("send-push error:", err);
    return Response.json(
      { ok: false, error: err instanceof Error ? err.message : String(err) },
      { status: 500 },
    );
  }
});
