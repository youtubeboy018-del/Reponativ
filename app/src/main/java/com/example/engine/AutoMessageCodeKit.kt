package com.example.engine

import com.example.model.AppProject
import com.example.model.CustomNotificationConfig

data class AutoMessageCodeBundle(
    val firebaseBaseUrl: String,
    val messagesEndpoint: String,
    val channelId: String,
    val adminSnippet: String,
    val userSnippet: String,
    val aiPrompt: String
)

/**
 * Generates clean, customizable, AI-friendly Admin Panel & User App integration code
 * for targeted Auto Messages (All users, specific joined user IDs, or match/room groups)
 * powered by the user's own Firebase Realtime Database URL.
 */
object AutoMessageCodeKit {

    private const val USER_START_MARKER = "<!-- FSN-AUTO-USER-START -->"
    private const val USER_END_MARKER = "<!-- FSN-AUTO-USER-END -->"

    fun resolveFirebaseBaseUrl(config: CustomNotificationConfig): String {
        val raw = config.autoSenderFirebaseBaseUrl.trim()
            .ifBlank { config.adminCustomEndpoint.trim() }
            .ifBlank { config.adminDatabaseUrlOrCode.trim() }
        val withoutQuery = raw.substringBefore('?').trimEnd('/')
        val idxFsn = withoutQuery.indexOf("/fsn_")
        val clean = if (idxFsn > 0) withoutQuery.substring(0, idxFsn) else withoutQuery
        return clean.removeSuffix(".json")
    }

    fun generateBundle(
        project: AppProject,
        config: CustomNotificationConfig,
        isBn: Boolean = true
    ): AutoMessageCodeBundle {
        val ensured = AdminNotificationApi.ensureCredentials(config)
        val baseUrl = resolveFirebaseBaseUrl(ensured).ifBlank { "https://YOUR-PROJECT-default-rtdb.firebaseio.com" }
        val channelId = ensured.adminChannelId.ifBlank { "fsn_default" }
        val matchNode = ensured.autoSenderMatchPath.trim('/').ifBlank { "tournaments" }
        val endpoint = "$baseUrl/fsn_auto_messages/$channelId.json"
        val senderName = ensured.senderName.ifBlank { project.appName }.ifBlank { "App Admin" }
        val pollSeconds = ensured.adminPollSeconds.coerceIn(5, 120)

        val adminSnippet = buildAdminSnippet(
            appName = project.appName,
            senderName = senderName,
            baseUrl = baseUrl,
            messagesEndpoint = endpoint,
            matchNode = matchNode,
            channelId = channelId,
            isBn = isBn
        )
        val userSnippet = buildUserSnippet(
            senderName = senderName,
            messagesEndpoint = endpoint,
            pollSeconds = pollSeconds,
            channelId = channelId
        )
        val aiPrompt = buildAiPrompt(
            appName = project.appName,
            baseUrl = baseUrl,
            messagesEndpoint = endpoint,
            matchNode = matchNode,
            channelId = channelId,
            adminSnippet = adminSnippet,
            userSnippet = userSnippet,
            isBn = isBn
        )

        return AutoMessageCodeBundle(
            firebaseBaseUrl = baseUrl,
            messagesEndpoint = endpoint,
            channelId = channelId,
            adminSnippet = adminSnippet,
            userSnippet = userSnippet,
            aiPrompt = aiPrompt
        )
    }

    private fun buildAdminSnippet(
        appName: String,
        senderName: String,
        baseUrl: String,
        messagesEndpoint: String,
        matchNode: String,
        channelId: String,
        isBn: Boolean
    ): String {
        val commentHeader = if (isBn) {
            "// Faysal Native অটোমেটিক মেসেজ SDK ($appName)\n// এই কোডটি আপনার অ্যাডমিন প্যানেলের </body> ট্যাগের আগে যুক্ত করুন।"
        } else {
            "// Faysal Native Auto Message SDK ($appName)\n// Paste this before </body> in your Admin Panel HTML."
        }
        return """
<!-- FSN-AUTO-ADMIN-START -->
<script>
$commentHeader
(function () {
  var CONFIG = {
    firebaseBaseUrl: ${jsQuote(baseUrl)},
    messagesEndpoint: ${jsQuote(messagesEndpoint)},
    matchNode: ${jsQuote(matchNode)},
    channelId: ${jsQuote(channelId)},
    sender: ${jsQuote(senderName)}
  };

  async function postPacket(opts) {
    var payload = {
      id: "msg_" + Date.now() + "_" + Math.random().toString(36).slice(2, 8),
      ts: Date.now(),
      sender: String(opts.sender || CONFIG.sender),
      title: String(opts.title || "Notification"),
      body: String(opts.body || ""),
      // Empty targetUsers & targetGroup => goes to ALL users
      targetUsers: Array.isArray(opts.targetUsers) ? opts.targetUsers.map(String) : [],
      targetGroup: opts.targetGroup ? String(opts.targetGroup) : "",
      // Optional future timestamp (ms) for auto-scheduled delivery
      sendAtMs: Number(opts.sendAtMs || 0),
      meta: opts.meta || {}
    };
    var res = await fetch(CONFIG.messagesEndpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload)
    });
    if (!res.ok) throw new Error("Firebase push failed: " + res.status);
    return Object.assign({ firebaseKey: (await res.json()).name }, payload);
  }

  // Public API — customize freely or connect with your tournament/join logic!
  window.FaysalAutoMessage = {
    config: CONFIG,

    // 1. Send to ALL users
    sendToAll: function (title, body, meta) {
      return postPacket({ title: title, body: body, meta: meta });
    },

    // 2. Send ONLY to specific joined users (e.g., 3 players who joined a match)
    sendToUsers: function (userIds, title, body, meta) {
      return postPacket({
        title: title,
        body: body,
        targetUsers: userIds || [],
        meta: meta
      });
    },

    // 3. Send ONLY to users inside a specific match/room group
    sendToGroup: function (groupId, title, body, meta) {
      return postPacket({
        title: title,
        body: body,
        targetGroup: groupId || "",
        meta: meta
      });
    },

    // 4. Schedule automatic message (e.g., Room ID & Password X minutes before match)
    scheduleMessage: function (opts) {
      return postPacket(opts || {});
    },

    // Helper: Send Tournament Room ID & Password to joined players only
    sendRoomDetails: function (opts) {
      var matchName = (opts && opts.matchName) || "Tournament Match";
      var roomId = (opts && opts.roomId) || "";
      var roomPass = (opts && opts.roomPassword) || "";
      var title = matchName + " - Room Details";
      var body = "Room ID: " + roomId + " | Password: " + roomPass;
      return postPacket({
        title: title,
        body: body,
        targetUsers: (opts && opts.joinedUserIds) || [],
        targetGroup: (opts && opts.matchId) || "",
        sendAtMs: (opts && opts.sendAtMs) || 0,
        meta: { type: "room_details", matchId: (opts && opts.matchId) || "", roomId: roomId }
      });
    }
  };
})();
</script>
<!-- FSN-AUTO-ADMIN-END -->
""".trimIndent()
    }

    private fun buildUserSnippet(
        senderName: String,
        messagesEndpoint: String,
        pollSeconds: Int,
        channelId: String
    ): String {
        val pollMs = pollSeconds * 1000
        return """
$USER_START_MARKER
<script>
// Faysal Native User Auto Message Listener (supports ALL, specific targetUsers, and targetGroup)
(function () {
  var ENDPOINT = ${jsQuote(messagesEndpoint)};
  var SEEN_KEY = "fsn_seen_${channelId}";
  var USER_KEY = "fsn_uid_${channelId}";
  var GROUPS_KEY = "fsn_groups_${channelId}";
  var DEFAULT_SENDER = ${jsQuote(senderName)};

  function getList(key) {
    try { return JSON.parse(localStorage.getItem(key) || "[]"); } catch (e) { return []; }
  }
  function setList(key, arr) {
    try { localStorage.setItem(key, JSON.stringify(arr.slice(-200))); } catch (e) {}
  }

  function getCurrentUserId() {
    return (localStorage.getItem(USER_KEY) || "").trim();
  }
  function getJoinedGroups() {
    return getList(GROUPS_KEY);
  }

  function isTargetedToMe(msg) {
    var users = Array.isArray(msg.targetUsers) ? msg.targetUsers.map(String).filter(Boolean) : [];
    var group = (msg.targetGroup || "").trim();
    if (users.length === 0 && !group) return true; // broadcast to ALL
    var myUid = getCurrentUserId();
    if (myUid && users.indexOf(myUid) !== -1) return true;
    var myGroups = getJoinedGroups();
    if (group && myGroups.indexOf(group) !== -1) return true;
    return false;
  }

  function showNativeNotification(msg) {
    var title = String(msg.title || DEFAULT_SENDER);
    var body = String(msg.body || "");
    var nid = Math.abs(hashCode(String(msg.id || title))) || Math.floor(Math.random() * 100000);
    if (window.HopeNative && typeof window.HopeNative.notifyWithId === "function") {
      window.HopeNative.notifyWithId(nid, String(msg.sender || DEFAULT_SENDER), title, body);
      return;
    }
    if (window.HopeNative && typeof window.HopeNative.notify === "function") {
      window.HopeNative.notify(title, body);
      return;
    }
    if ("Notification" in window && Notification.permission === "granted") {
      new Notification(title, { body: body });
    }
  }

  function hashCode(s) {
    var h = 0;
    for (var i = 0; i < s.length; i++) {
      h = ((h << 5) - h) + s.charCodeAt(i);
      h |= 0;
    }
    return h;
  }

  async function pollMessages() {
    try {
      var res = await fetch(ENDPOINT, { cache: "no-store" });
      if (!res.ok) return;
      var data = await res.json();
      if (!data || typeof data !== "object") return;
      var seen = getList(SEEN_KEY);
      var now = Date.now();
      Object.keys(data).forEach(function (k) {
        var msg = data[k];
        if (!msg || typeof msg !== "object") return;
        var id = String(msg.id || k);
        if (seen.indexOf(id) !== -1) return;
        // Wait until scheduled sendAtMs arrives
        if (Number(msg.sendAtMs || 0) > now) return;
        // Skip very old messages (> 24 hours)
        if (msg.ts && (now - Number(msg.ts)) > 86400000) {
          seen.push(id);
          return;
        }
        seen.push(id);
        if (isTargetedToMe(msg)) {
          showNativeNotification(msg);
          if (typeof window.onFaysalAutoMessage === "function") {
            window.onFaysalAutoMessage(msg);
          }
        }
      });
      setList(SEEN_KEY, seen);
    } catch (e) {}
  }

  // Call these from your user app when player logs in or joins a match!
  window.FaysalUserPush = {
    setUserId: function (uid) {
      localStorage.setItem(USER_KEY, String(uid || "").trim());
    },
    joinGroup: function (groupId) {
      var g = String(groupId || "").trim();
      if (!g) return;
      var list = getJoinedGroups();
      if (list.indexOf(g) === -1) { list.push(g); setList(GROUPS_KEY, list); }
    },
    leaveGroup: function (groupId) {
      var g = String(groupId || "").trim();
      setList(GROUPS_KEY, getJoinedGroups().filter(function (x) { return x !== g; }));
    },
    pollNow: pollMessages
  };

  pollMessages();
  setInterval(pollMessages, $pollMs);
})();
</script>
$USER_END_MARKER
""".trimIndent()
    }

    private fun buildAiPrompt(
        appName: String,
        baseUrl: String,
        messagesEndpoint: String,
        matchNode: String,
        channelId: String,
        adminSnippet: String,
        userSnippet: String,
        isBn: Boolean
    ): String {
        return if (isBn) {
            """
আমার অ্যাপ "$appName"-এর জন্য নিচের Faysal Native অটোমেটিক মেসেজ সিস্টেমটি আমার অ্যাডমিন প্যানেল ও ইউজার অ্যাপে নিজের মতো কাস্টমাইজ করে দাও:

• Firebase Base URL: $baseUrl
• Messages Endpoint: $messagesEndpoint
• Match / Tournament Node: /$matchNode
• Channel ID: $channelId

আমি চাই:
1. অ্যাডমিন প্যানেল থেকে আমি যেন সব ইউজারকে (`sendToAll`), নির্দিষ্ট কয়েকজন জয়েন করা ইউজারকে (`sendToUsers(["uid1","uid2","uid3"])`), অথবা নির্দিষ্ট ম্যাচ গ্রুপে (`sendToGroup("match_101")`) মেসেজ/নোটিফিকেশন পাঠাতে পারি।
2. টুর্নামেন্টে যারা জয়েন করেছে শুধু তাদের কাছেই যেন ম্যাচের রুম আইডি ও পাসওয়ার্ড নির্দিষ্ট সময়ে (`sendAtMs`) অটোমেটিক যায়।
3. ইউজার অ্যাপে লগইন বা ম্যাচে জয়েন করলে যেন `window.FaysalUserPush.setUserId(uid)` ও `window.FaysalUserPush.joinGroup(matchId)` কল হয়।

--- অ্যাডমিন প্যানেল কোড ---
$adminSnippet

--- ইউজার অ্যাপ কোড ---
$userSnippet
""".trimIndent()
        } else {
            """
Please customize and integrate this Faysal Native Auto Message system into my "$appName" Admin Panel and User App:

• Firebase Base URL: $baseUrl
• Messages Endpoint: $messagesEndpoint
• Match / Tournament Node: /$matchNode
• Channel ID: $channelId

Requirements:
1. Allow sending notifications to ALL users (`sendToAll`), ONLY specific joined users (`sendToUsers(["uid1","uid2","uid3"])`), or a specific match/room group (`sendToGroup("match_101")`).
2. Support automatic scheduled delivery (`sendAtMs`) for Tournament Room ID & Password so only joined players receive them.
3. In the User App, call `window.FaysalUserPush.setUserId(uid)` on login and `window.FaysalUserPush.joinGroup(matchId)` when joining a match.

--- Admin Panel Code ---
$adminSnippet

--- User App Code ---
$userSnippet
""".trimIndent()
        }
    }

    fun injectUserAutoMessageIntoHtml(
        existingHtml: String,
        project: AppProject,
        config: CustomNotificationConfig
    ): String {
        val snippet = generateBundle(project, config).userSnippet
        val stripped = stripMarkerBlock(existingHtml, USER_START_MARKER, USER_END_MARKER)
        val closeBodyIdx = stripped.lastIndexOf("</body>", ignoreCase = true)
        return if (closeBodyIdx >= 0) {
            stripped.substring(0, closeBodyIdx) + "\n" + snippet + "\n" + stripped.substring(closeBodyIdx)
        } else {
            stripped + "\n" + snippet
        }
    }

    private fun stripMarkerBlock(source: String, startMarker: String, endMarker: String): String {
        val startIdx = source.indexOf(startMarker)
        if (startIdx < 0) return source
        val endIdx = source.indexOf(endMarker, startIdx)
        if (endIdx < 0) return source
        return source.removeRange(startIdx, endIdx + endMarker.length).trimEnd()
    }

    private fun jsQuote(raw: String): String {
        val escaped = raw
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("<", "\\u003C")
            .replace(">", "\\u003E")
        return "\"$escaped\""
    }
}
