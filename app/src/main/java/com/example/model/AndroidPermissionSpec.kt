package com.example.model

enum class PermissionCategory(val labelEn: String, val labelBn: String) {
    NETWORK("Network & Connectivity", "নেটওয়ার্ক ও ইন্টারনেট"),
    CAMERA_MEDIA("Camera & Media", "ক্যামেরা ও মিডিয়া"),
    LOCATION("Location & GPS", "লোকেশন ও জিপিএস"),
    AUDIO("Audio & Microphone", "অডিও ও মাইক্রোফোন"),
    NOTIFICATIONS("Notifications & Power", "নোটিফিকেশন ও পাওয়ার"),
    BLUETOOTH_HARDWARE("Bluetooth, NFC & Sensors", "ব্লুটুথ, এনএফসি ও সেন্সর"),
    PERSONAL_DATA("Contacts & Calendar", "কন্টাক্ট ও ক্যালেন্ডার"),
    MESSAGING("SMS & Messaging", "এসএমএস ও মেসেজিং")
}

enum class ProtectionLevel(val badgeEn: String, val badgeBn: String) {
    NORMAL("Install-Time", "অটো পারমিশন"),
    RUNTIME("Runtime Prompt", "রানটাইম প্রম্পট"),
    PLAY_SENSITIVE("Play Declaration", "প্লে-স্টোর সতর্কতা")
}

data class AndroidPermissionSpec(
    val id: String,
    val manifestName: String,
    val titleEn: String,
    val titleBn: String,
    val descriptionEn: String,
    val descriptionBn: String,
    val category: PermissionCategory,
    val protectionLevel: ProtectionLevel,
    val isRecommendedEssential: Boolean = false,
    val canTestLiveInSandbox: Boolean = false,
    val bridgeHook: String
)

object PermissionCatalog {
    val allPermissions: List<AndroidPermissionSpec> = listOf(
        // Network & Connectivity
        AndroidPermissionSpec(
            id = "INTERNET",
            manifestName = "android.permission.INTERNET",
            titleEn = "Internet Access",
            titleBn = "ইন্টারনেট অ্যাক্সেস",
            descriptionEn = "Allows the native app and HTML APIs to fetch online data, images, and REST endpoints.",
            descriptionBn = "নেটিভ অ্যাপ ও HTML এপিআই থেকে অনলাইন ডেটা ও রিসোর্স লোড করার অনুমতি।",
            category = PermissionCategory.NETWORK,
            protectionLevel = ProtectionLevel.NORMAL,
            isRecommendedEssential = true,
            canTestLiveInSandbox = true,
            bridgeHook = "fetch() / HopeNative.isOnline()"
        ),
        AndroidPermissionSpec(
            id = "ACCESS_NETWORK_STATE",
            manifestName = "android.permission.ACCESS_NETWORK_STATE",
            titleEn = "Network State",
            titleBn = "নেটওয়ার্ক স্ট্যাটাস",
            descriptionEn = "Detects Wi-Fi, 4G/5G connectivity, and offline mode inside your native app.",
            descriptionBn = "ওয়াই-ফাই, মোবাইল ডেটা ও অফলাইন অবস্থা শনাক্ত করার অনুমতি।",
            category = PermissionCategory.NETWORK,
            protectionLevel = ProtectionLevel.NORMAL,
            isRecommendedEssential = true,
            canTestLiveInSandbox = true,
            bridgeHook = "HopeNative.getNetworkType()"
        ),
        AndroidPermissionSpec(
            id = "ACCESS_WIFI_STATE",
            manifestName = "android.permission.ACCESS_WIFI_STATE",
            titleEn = "Wi-Fi Information",
            titleBn = "ওয়াই-ফাই তথ্য",
            descriptionEn = "Reads current Wi-Fi connection status and signal link info.",
            descriptionBn = "বর্তমান ওয়াই-ফাই কানেকশন ও সিগন্যাল তথ্য দেখার অনুমতি।",
            category = PermissionCategory.NETWORK,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "HopeNative.getWifiStatus()"
        ),
        AndroidPermissionSpec(
            id = "CHANGE_NETWORK_STATE",
            manifestName = "android.permission.CHANGE_NETWORK_STATE",
            titleEn = "Change Network State",
            titleBn = "নেটওয়ার্ক সংযোগ পরিবর্তন",
            descriptionEn = "Allows toggling or switching active cellular/Wi-Fi network requests.",
            descriptionBn = "অ্যাপ থেকে মোবাইল ডেটা বা নেটওয়ার্ক কানেকশন পরিবর্তনের অনুমতি।",
            category = PermissionCategory.NETWORK,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "ConnectivityManager.requestNetwork()"
        ),
        AndroidPermissionSpec(
            id = "CHANGE_WIFI_STATE",
            manifestName = "android.permission.CHANGE_WIFI_STATE",
            titleEn = "Control Wi-Fi State",
            titleBn = "ওয়াই-ফাই নিয়ন্ত্রণ",
            descriptionEn = "Enables local Wi-Fi scanning and IoT device hotspot connections.",
            descriptionBn = "IoT বা হটস্পট অ্যাপের জন্য ওয়াই-ফাই স্ক্যান ও সংযোগ নিয়ন্ত্রণ।",
            category = PermissionCategory.NETWORK,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "WifiManager"
        ),

        // Camera & Media
        AndroidPermissionSpec(
            id = "CAMERA",
            manifestName = "android.permission.CAMERA",
            titleEn = "Camera",
            titleBn = "ক্যামেরা",
            descriptionEn = "Enables QR/barcode capture, photo uploads, and WebRTC camera access.",
            descriptionBn = "ছবি তোলা, কিউআর স্ক্যানিং এবং লাইভ ক্যামেরা ব্যবহারের অনুমতি।",
            category = PermissionCategory.CAMERA_MEDIA,
            protectionLevel = ProtectionLevel.RUNTIME,
            isRecommendedEssential = false,
            canTestLiveInSandbox = true,
            bridgeHook = "navigator.mediaDevices / <input capture>"
        ),
        AndroidPermissionSpec(
            id = "FLASHLIGHT",
            manifestName = "android.permission.FLASHLIGHT",
            titleEn = "Flashlight Control",
            titleBn = "ফ্ল্যাশলাইট কন্ট্রোল",
            descriptionEn = "Allows toggling device camera torch/flash from native buttons.",
            descriptionBn = "অ্যাপের ভেতর থেকে ফোনের ফ্ল্যাশলাইট চালু/বন্ধ করার অনুমতি।",
            category = PermissionCategory.CAMERA_MEDIA,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "HopeNative.toggleTorch()"
        ),
        AndroidPermissionSpec(
            id = "READ_MEDIA_IMAGES",
            manifestName = "android.permission.READ_MEDIA_IMAGES",
            titleEn = "Gallery Images (Android 13+)",
            titleBn = "গ্যালারি ছবি (Android 13+)",
            descriptionEn = "Only needed for custom gallery browsers. Prefer zero-permission Photo Picker for Play Store.",
            descriptionBn = "গ্যালারি ব্রাউজারের জন্য। প্লে-স্টোরের জন্য Photo Picker ব্যবহার করা নিরাপদ।",
            category = PermissionCategory.CAMERA_MEDIA,
            protectionLevel = ProtectionLevel.PLAY_SENSITIVE,
            bridgeHook = "PhotoPicker / <input type=\"file\">"
        ),
        AndroidPermissionSpec(
            id = "READ_MEDIA_VIDEO",
            manifestName = "android.permission.READ_MEDIA_VIDEO",
            titleEn = "Gallery Videos (Android 13+)",
            titleBn = "গ্যালারি ভিডিও (Android 13+)",
            descriptionEn = "Needed only if your app manages local video libraries directly.",
            descriptionBn = "লোকাল ভিডিও লাইব্রেরি ম্যানেজ করার প্রয়োজনে।",
            category = PermissionCategory.CAMERA_MEDIA,
            protectionLevel = ProtectionLevel.PLAY_SENSITIVE,
            bridgeHook = "PhotoPickerVideo"
        ),
        AndroidPermissionSpec(
            id = "ACCESS_MEDIA_LOCATION",
            manifestName = "android.permission.ACCESS_MEDIA_LOCATION",
            titleEn = "Photo EXIF Location",
            titleBn = "ছবির লোকেশন তথ্য (EXIF)",
            descriptionEn = "Reads GPS coordinates embedded in user-selected photos.",
            descriptionBn = "গ্যালারির ছবিতে থাকা লোকেশন তথ্য পড়ার অনুমতি।",
            category = PermissionCategory.CAMERA_MEDIA,
            protectionLevel = ProtectionLevel.RUNTIME,
            bridgeHook = "MediaStore.setRequireOriginal()"
        ),

        // Location & GPS
        AndroidPermissionSpec(
            id = "ACCESS_COARSE_LOCATION",
            manifestName = "android.permission.ACCESS_COARSE_LOCATION",
            titleEn = "Approximate Location",
            titleBn = "সাধারণ লোকেশন",
            descriptionEn = "City/neighborhood-level location for weather, store locators, and local feeds.",
            descriptionBn = "আবহাওয়া বা কাছাকাছি সেবার জন্য আনুমানিক লোকেশন অনুমতি।",
            category = PermissionCategory.LOCATION,
            protectionLevel = ProtectionLevel.RUNTIME,
            canTestLiveInSandbox = true,
            bridgeHook = "navigator.geolocation.getCurrentPosition()"
        ),
        AndroidPermissionSpec(
            id = "ACCESS_FINE_LOCATION",
            manifestName = "android.permission.ACCESS_FINE_LOCATION",
            titleEn = "Precise GPS Location",
            titleBn = "নির্ভুল জিপিএস লোকেশন",
            descriptionEn = "Exact GPS coordinates for maps, delivery tracking, and ride apps.",
            descriptionBn = "ম্যাপ, ডেলিভারি ট্র্যাকিং ও নেভিগেশনের জন্য নির্ভুল জিপিএস অনুমতি।",
            category = PermissionCategory.LOCATION,
            protectionLevel = ProtectionLevel.RUNTIME,
            bridgeHook = "navigator.geolocation (enableHighAccuracy)"
        ),
        AndroidPermissionSpec(
            id = "ACCESS_BACKGROUND_LOCATION",
            manifestName = "android.permission.ACCESS_BACKGROUND_LOCATION",
            titleEn = "Background Location",
            titleBn = "ব্যাকগ্রাউন্ড লোকেশন",
            descriptionEn = "Requires strict Google Play Console justification video. Avoid unless core tracking fails.",
            descriptionBn = "অ্যাপ বন্ধ থাকলেও লোকেশন ট্র্যাকিং (প্লে-স্টোরে আলাদা অনুমোদন লাগে)।",
            category = PermissionCategory.LOCATION,
            protectionLevel = ProtectionLevel.PLAY_SENSITIVE,
            bridgeHook = "HopeNative.startBackgroundGeo()"
        ),

        // Audio & Microphone
        AndroidPermissionSpec(
            id = "RECORD_AUDIO",
            manifestName = "android.permission.RECORD_AUDIO",
            titleEn = "Microphone / Voice",
            titleBn = "মাইক্রোফোন ও ভয়েস",
            descriptionEn = "Enables voice notes, speech search, audio recording, and voice calls.",
            descriptionBn = "ভয়েস সার্চ, অডিও রেকর্ডিং ও কলিং ফিচারের অনুমতি।",
            category = PermissionCategory.AUDIO,
            protectionLevel = ProtectionLevel.RUNTIME,
            canTestLiveInSandbox = true,
            bridgeHook = "MediaRecorder / SpeechRecognition"
        ),
        AndroidPermissionSpec(
            id = "MODIFY_AUDIO_SETTINGS",
            manifestName = "android.permission.MODIFY_AUDIO_SETTINGS",
            titleEn = "Audio Routing",
            titleBn = "অডিও সেটিংস কন্ট্রোল",
            descriptionEn = "Allows switching speakerphone, earpiece, and media volume routing.",
            descriptionBn = "স্পিকারফোন ও মিডিয়া অডিও আউটপুট নিয়ন্ত্রণের অনুমতি।",
            category = PermissionCategory.AUDIO,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "HopeNative.setSpeakerphone()"
        ),
        AndroidPermissionSpec(
            id = "READ_MEDIA_AUDIO",
            manifestName = "android.permission.READ_MEDIA_AUDIO",
            titleEn = "Music & Audio Files",
            titleBn = "অডিও ও মিউজিক ফাইল",
            descriptionEn = "Allows HTML5 music players to browse MP3/audio tracks stored on the device.",
            descriptionBn = "মিউজিক প্লেয়ার অ্যাপের জন্য ডিভাইসের অডিও ফাইল পড়ার অনুমতি।",
            category = PermissionCategory.AUDIO,
            protectionLevel = ProtectionLevel.PLAY_SENSITIVE,
            bridgeHook = "<audio> / MediaStore.Audio"
        ),

        // Notifications & Power
        AndroidPermissionSpec(
            id = "POST_NOTIFICATIONS",
            manifestName = "android.permission.POST_NOTIFICATIONS",
            titleEn = "Notifications (Android 10+)",
            titleBn = "নোটিফিকেশন (Android 10+)",
            descriptionEn = "Works on Android 10 to 15+ (auto-enabled on Android 10–12, runtime prompt on Android 13+).",
            descriptionBn = "Android 10 থেকে 15+ সব মোবাইলে কাজ করবে (Android 10–12 তে অটো চালু, 13+ এ পারমিশন চাইবে)।",
            category = PermissionCategory.NOTIFICATIONS,
            protectionLevel = ProtectionLevel.RUNTIME,
            isRecommendedEssential = true,
            canTestLiveInSandbox = true,
            bridgeHook = "HopeNative.notify(title, message)"
        ),
        AndroidPermissionSpec(
            id = "VIBRATE",
            manifestName = "android.permission.VIBRATE",
            titleEn = "Haptics & Vibration",
            titleBn = "ভাইব্রেশন ও হ্যাপটিক",
            descriptionEn = "Tactile vibration feedback when tapping native buttons or receiving alerts.",
            descriptionBn = "বাটন ক্লিক বা অ্যালার্টে ফোন ভাইব্রেট করার অনুমতি।",
            category = PermissionCategory.NOTIFICATIONS,
            protectionLevel = ProtectionLevel.NORMAL,
            isRecommendedEssential = true,
            canTestLiveInSandbox = true,
            bridgeHook = "navigator.vibrate() / HopeNative.vibrate()"
        ),
        AndroidPermissionSpec(
            id = "WAKE_LOCK",
            manifestName = "android.permission.WAKE_LOCK",
            titleEn = "Keep Screen Awake",
            titleBn = "স্ক্রিন সচল রাখা",
            descriptionEn = "Prevents screen sleep during video playback, reading, or timers.",
            descriptionBn = "ভিডিও দেখা বা টাইমার চলার সময় স্ক্রিন অফ না হওয়ার অনুমতি।",
            category = PermissionCategory.NOTIFICATIONS,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "HopeNative.keepAwake(true)"
        ),
        AndroidPermissionSpec(
            id = "RECEIVE_BOOT_COMPLETED",
            manifestName = "android.permission.RECEIVE_BOOT_COMPLETED",
            titleEn = "Boot Reminder Reschedule",
            titleBn = "রিস্টার্টের পর অ্যালার্ম চালু",
            descriptionEn = "Restores scheduled local notifications after device reboot.",
            descriptionBn = "ফোন রিস্টার্টের পর শিডিউল করা নোটিফিকেশন পুনরায় চালু করা।",
            category = PermissionCategory.NOTIFICATIONS,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "WorkManager Boot Receiver"
        ),
        AndroidPermissionSpec(
            id = "FOREGROUND_SERVICE",
            manifestName = "android.permission.FOREGROUND_SERVICE",
            titleEn = "Background Service",
            titleBn = "ব্যাকগ্রাউন্ড সার্ভিস",
            descriptionEn = "Runs ongoing audio playback, file uploads, or live sync cleanly.",
            descriptionBn = "ব্যাকগ্রাউন্ডে অডিও প্লেয়ার বা ফাইল ডাউনলোড চালু রাখার অনুমতি।",
            category = PermissionCategory.NOTIFICATIONS,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "ForegroundService"
        ),

        // Bluetooth, NFC & Sensors
        AndroidPermissionSpec(
            id = "BLUETOOTH_CONNECT",
            manifestName = "android.permission.BLUETOOTH_CONNECT",
            titleEn = "Bluetooth Connect",
            titleBn = "ব্লুটুথ কানেক্ট",
            descriptionEn = "Connects to paired thermal printers, wearables, and audio devices.",
            descriptionBn = "পেয়ার করা ব্লুটুথ প্রিন্টার, স্পিকার বা ডিভাইসে যুক্ত হওয়ার অনুমতি।",
            category = PermissionCategory.BLUETOOTH_HARDWARE,
            protectionLevel = ProtectionLevel.RUNTIME,
            canTestLiveInSandbox = true,
            bridgeHook = "HopeNative.connectBluetooth()"
        ),
        AndroidPermissionSpec(
            id = "BLUETOOTH_SCAN",
            manifestName = "android.permission.BLUETOOTH_SCAN",
            titleEn = "Bluetooth Scan",
            titleBn = "ব্লুটুথ স্ক্যান",
            descriptionEn = "Discovers nearby BLE beacons, smart sensors, and POS hardware.",
            descriptionBn = "আশেপাশের ব্লুটুথ ডিভাইস ও সেন্সর খোঁজার অনুমতি।",
            category = PermissionCategory.BLUETOOTH_HARDWARE,
            protectionLevel = ProtectionLevel.RUNTIME,
            bridgeHook = "navigator.bluetooth.requestDevice()"
        ),
        AndroidPermissionSpec(
            id = "NFC",
            manifestName = "android.permission.NFC",
            titleEn = "NFC Tap & Tag",
            titleBn = "এনএফসি (NFC)",
            descriptionEn = "Reads smart NFC cards, tags, and contactless check-in tokens.",
            descriptionBn = "এনএফসি কার্ড বা ট্যাগ স্ক্যান করার অনুমতি।",
            category = PermissionCategory.BLUETOOTH_HARDWARE,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "NDEFReader / HopeNative.readNfc()"
        ),
        AndroidPermissionSpec(
            id = "USE_BIOMETRIC",
            manifestName = "android.permission.USE_BIOMETRIC",
            titleEn = "Fingerprint / Biometric Lock",
            titleBn = "ফিঙ্গারপ্রিন্ট / বায়োমেট্রিক",
            descriptionEn = "Secures app login or checkout screens with Android BiometricPrompt.",
            descriptionBn = "ফিঙ্গারপ্রিন্ট বা ফেস-আইডি দিয়ে অ্যাপ লক করার অনুমতি।",
            category = PermissionCategory.BLUETOOTH_HARDWARE,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "HopeNative.authenticateBiometric()"
        ),
        AndroidPermissionSpec(
            id = "ACTIVITY_RECOGNITION",
            manifestName = "android.permission.ACTIVITY_RECOGNITION",
            titleEn = "Step & Motion Sensors",
            titleBn = "স্টেপ ও অ্যাক্টিভিটি সেন্সর",
            descriptionEn = "Tracks walking/running steps for fitness and wellness apps.",
            descriptionBn = "হাঁটা বা ব্যায়ামের স্টেপ কাউন্টার ট্র্যাক করার অনুমতি।",
            category = PermissionCategory.BLUETOOTH_HARDWARE,
            protectionLevel = ProtectionLevel.RUNTIME,
            bridgeHook = "HopeNative.getStepCount()"
        ),
        AndroidPermissionSpec(
            id = "BODY_SENSORS",
            manifestName = "android.permission.BODY_SENSORS",
            titleEn = "Body & Heart Sensors",
            titleBn = "বডি ও হার্ট-রেট সেন্সর",
            descriptionEn = "Reads heart-rate and biometric fitness sensors for health web apps.",
            descriptionBn = "হেলথ ও ফিটনেস অ্যাপের জন্য হার্ট-রেট সেন্সর ব্যবহারের অনুমতি।",
            category = PermissionCategory.BLUETOOTH_HARDWARE,
            protectionLevel = ProtectionLevel.RUNTIME,
            bridgeHook = "Sensor.TYPE_HEART_RATE"
        ),
        AndroidPermissionSpec(
            id = "HIGH_SAMPLING_RATE_SENSORS",
            manifestName = "android.permission.HIGH_SAMPLING_RATE_SENSORS",
            titleEn = "High-Speed Gyro & Motion",
            titleBn = "হাই-স্পিড জাইরো ও গেম সেন্সর",
            descriptionEn = "Enables >200Hz accelerometer & gyroscope for smooth HTML5 games & VR.",
            descriptionBn = "HTML5 গেম ও মোশন কন্ট্রোলের জন্য দ্রুতগতির জাইরো সেন্সর অনুমতি।",
            category = PermissionCategory.BLUETOOTH_HARDWARE,
            protectionLevel = ProtectionLevel.NORMAL,
            bridgeHook = "DeviceMotionEvent"
        ),

        // Personal Data
        AndroidPermissionSpec(
            id = "READ_CONTACTS",
            manifestName = "android.permission.READ_CONTACTS",
            titleEn = "Read Contacts",
            titleBn = "কন্টাক্ট তালিকা",
            descriptionEn = "Lets users pick friends for invites, top-ups, or messaging apps.",
            descriptionBn = "ইনভাইট বা রিচার্জের জন্য ফোনবুক থেকে কন্টাক্ট নির্বাচন করা।",
            category = PermissionCategory.PERSONAL_DATA,
            protectionLevel = ProtectionLevel.RUNTIME,
            bridgeHook = "HopeNative.pickContact()"
        ),
        AndroidPermissionSpec(
            id = "READ_CALENDAR",
            manifestName = "android.permission.READ_CALENDAR",
            titleEn = "Calendar Events",
            titleBn = "ক্যালেন্ডার ইভেন্ট",
            descriptionEn = "Reads upcoming appointments and events from device calendar.",
            descriptionBn = "ফোনের ক্যালেন্ডার থেকে ইভেন্ট ও অ্যাপয়েন্টমেন্ট দেখার অনুমতি।",
            category = PermissionCategory.PERSONAL_DATA,
            protectionLevel = ProtectionLevel.RUNTIME,
            bridgeHook = "HopeNative.getCalendarEvents()"
        ),

        // SMS & Messaging (Exported APK only)
        AndroidPermissionSpec(
            id = "READ_SMS",
            manifestName = "android.permission.READ_SMS",
            titleEn = "Read SMS Messages",
            titleBn = "এসএমএস পড়ার অনুমতি (SMS Reader)",
            descriptionEn = "Allows SMS Reader apps to read inbox SMS messages via HopeNative.readRecentSms(). Requires Play Console SMS declaration if published.",
            descriptionBn = "এসএমএস রিডার অ্যাপে ইনবক্সের মেসেজ পড়া ও HopeNative.readRecentSms() চালানোর অনুমতি দেয়।",
            category = PermissionCategory.MESSAGING,
            protectionLevel = ProtectionLevel.PLAY_SENSITIVE,
            bridgeHook = "HopeNative.readRecentSms(limit)"
        ),
        AndroidPermissionSpec(
            id = "RECEIVE_SMS",
            manifestName = "android.permission.RECEIVE_SMS",
            titleEn = "Receive Incoming SMS",
            titleBn = "নতুন এসএমএস গ্রহণ (OTP / Alert)",
            descriptionEn = "Monitors incoming SMS/OTP alerts live for verification or SMS reader apps. Requires Play Console declaration.",
            descriptionBn = "নতুন আসা এসএমএস বা OTP লাইভ ধরার অনুমতি (প্লে-স্টোরে আলাদা অনুমোদন লাগে)।",
            category = PermissionCategory.MESSAGING,
            protectionLevel = ProtectionLevel.PLAY_SENSITIVE,
            bridgeHook = "faysalSmsReceived / onFaysalSmsReceived"
        )
    )

    fun essentialIds(): Set<String> =
        allPermissions.filter { it.isRecommendedEssential }.map { it.id }.toSet()

    fun standardSafeIds(): Set<String> =
        allPermissions.filter { it.protectionLevel != ProtectionLevel.PLAY_SENSITIVE }.map { it.id }.toSet()

    fun allIds(): Set<String> =
        allPermissions.map { it.id }.toSet()

    fun findById(id: String): AndroidPermissionSpec? =
        allPermissions.find { it.id == id }
}
