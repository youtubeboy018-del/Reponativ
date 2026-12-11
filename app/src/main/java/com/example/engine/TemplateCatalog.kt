package com.example.engine

import com.example.model.RenderEngineMode
import com.example.model.SourceLanguage
import com.example.model.StarterTemplate

object TemplateCatalog {

    val starterHtmlDefault: String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <meta name="theme-color" content="#00DFAA" />
  <title>My Native App</title>
  <style>
    * { box-sizing: border-box; }
    body { font-family: system-ui, -apple-system, sans-serif; background: #0B0F14; color: #E2E8F0; margin: 0; padding: 16px 16px 82px; }
    header { background: linear-gradient(135deg, rgba(0,223,170,0.18), #141C28); border: 1px solid rgba(0,223,170,0.35); border-radius: 18px; padding: 18px; margin-bottom: 14px; }
    h1 { margin: 0 0 6px; font-size: 22px; color: #FFFFFF; }
    h2 { margin: 0 0 6px; font-size: 17px; color: #FFFFFF; }
    p { margin: 0 0 12px; color: #94A3B8; font-size: 14px; line-height: 1.5; }
    .card { background: #141C28; border: 1px solid #263345; border-radius: 16px; padding: 16px; margin-bottom: 14px; }
    input { width: 100%; background: #0B0F14; border: 1px solid #2D3D52; color: #FFFFFF; border-radius: 10px; padding: 11px 12px; margin-bottom: 10px; font-size: 14px; }
    button { width: 100%; background: #00DFAA; color: #00281E; border: 0; border-radius: 12px; padding: 12px 16px; font-weight: 700; font-size: 14px; cursor: pointer; }
    ul { background: #141C28; border: 1px solid #263345; border-radius: 16px; padding: 14px 16px 14px 32px; margin: 0; color: #CBD5E1; font-size: 14px; line-height: 1.8; }
    nav { position: fixed; left: 0; right: 0; bottom: 0; background: #111824; border-top: 1px solid #243042; display: flex; justify-content: space-around; padding: 10px 8px; }
    nav a { color: #00DFAA; text-decoration: none; font-weight: 600; font-size: 13px; }
  </style>
</head>
<body>
  <header>
    <h1>Welcome to Faysal Native</h1>
    <p>Converted from index.html with 100% exact layout fidelity &amp; native Android hardware bridge.</p>
    <button onclick="if(window.HopeNative) HopeNative.notify('Hello!', 'Running natively on Android')">Test Notification</button>
  </header>

  <nav>
    <a href="#home">Home</a>
    <a href="#tools">Tools</a>
    <a href="#profile">Profile</a>
  </nav>

  <section class="card">
    <h2>Native Device Bridge</h2>
    <p>Tap below to trigger real device vibration or test runtime permissions.</p>
    <button onclick="if(window.HopeNative) HopeNative.vibrate(120)">Vibrate Device</button>
  </section>

  <section class="card">
    <h2>Quick Feedback</h2>
    <input type="text" name="Full Name" placeholder="Enter your name..." />
    <input type="email" name="Email Address" placeholder="you@example.com" />
    <button onclick="if(window.HopeNative) HopeNative.toast('Form submitted natively!')">Submit Form</button>
  </section>

  <ul>
    <li>Exact HTML5, CSS &amp; JS structure preservation</li>
    <li>Protected APK &amp; Play Store AAB export</li>
    <li>Custom assets &amp; runtime permissions support</li>
  </ul>
</body>
</html>
    """.trimIndent()

    fun webviewFallbackHtml(appName: String, url: String): String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$appName</title>
  <style>
    body { margin: 0; font-family: system-ui, sans-serif; background: #0B0F14; color: #F8FAFC; display: flex; min-height: 100vh; align-items: center; justify-content: center; padding: 24px; }
    .box { max-width: 360px; width: 100%; background: #141C28; border: 1px solid #263345; border-radius: 18px; padding: 22px; text-align: center; }
    h2 { margin: 0 0 8px; color: #00DFAA; }
    p { margin: 0 0 14px; color: #94A3B8; font-size: 14px; line-height: 1.5; word-break: break-all; }
    a { display: inline-block; background: #00DFAA; color: #00281E; font-weight: 700; text-decoration: none; padding: 11px 18px; border-radius: 10px; }
  </style>
</head>
<body>
  <div class="box">
    <h2>$appName</h2>
    <p>Live Website Mode:<br/>$url</p>
    <a href="$url">Open Website</a>
  </div>
</body>
</html>
    """.trimIndent()

    val templates: List<StarterTemplate> = listOf(
        StarterTemplate(
            id = "webview_url_preset",
            titleEn = "WebView Preset (Website Link to APK)",
            titleBn = "WebView প্রিসেট (ওয়েবসাইট লিংক থেকে APK)",
            subtitleEn = "Enter any tournament, portal, or web app URL to wrap into a secured fullscreen APK/AAB with logo & push alerts.",
            subtitleBn = "যেকোনো টুর্নামেন্ট বা ওয়েবসাইটের লিংক দিয়েই ফুলস্ক্রিন APK/AAB বানান—লোগো, নোটিফিকেশন ও অ্যান্টি-হ্যাক প্রোটেকশনসহ।",
            defaultAppName = "My WebView App",
            defaultPackageName = "com.faysalnative.webviewapp",
            accentColorHex = 0xFF38BDF8,
            recommendedPermissions = setOf("INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS", "VIBRATE"),
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = SourceLanguage.WEBVIEW_URL,
            htmlContent = webviewFallbackHtml("My WebView App", "https://example.com")
        ),
        StarterTemplate(
            id = "tournament_multipage",
            titleEn = "Tournament Arena Multi-View Hub",
            titleBn = "টুর্নামেন্ট এরিনা মাল্টি-ভিউ হাব",
            subtitleEn = "Interactive tournament HTML5 starter with working tabs, match join modal, wallet bar & localStorage save.",
            subtitleBn = "ক্লিকেবল ম্যাচ কার্ড, জয়েন মডাল, ট্যাব সুইচিং ও ওয়ালেটসহ সম্পূর্ণ ইন্টারঅ্যাকটিভ টুর্নামেন্ট টেমপ্লেট।",
            defaultAppName = "Arena Pro",
            defaultPackageName = "com.faysalnative.arenapro",
            accentColorHex = 0xFF00DFAA,
            recommendedPermissions = setOf("INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS", "VIBRATE"),
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = SourceLanguage.HTML,
            htmlContent = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <title>Arena Pro Tournament</title>
  <style>
    * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
    body { margin: 0; font-family: system-ui, -apple-system, sans-serif; background: #0B0F17; color: #F1F5F9; padding-bottom: 76px; }
    .topbar { display: flex; justify-content: space-between; align-items: center; padding: 14px 16px; background: #111827; border-bottom: 1px solid #1F2937; position: sticky; top: 0; z-index: 10; }
    .brand { font-weight: 800; font-size: 18px; color: #00DFAA; }
    .wallet { background: #1E293B; border: 1px solid #00DFAA44; padding: 6px 12px; border-radius: 999px; font-size: 13px; font-weight: 700; color: #00DFAA; }
    .page { display: none; padding: 16px; }
    .page.active { display: block; }
    .card { background: #131B2B; border: 1px solid #243146; border-radius: 16px; padding: 15px; margin-bottom: 12px; }
    .badge { display: inline-block; background: #00DFAA22; color: #00DFAA; font-size: 11px; font-weight: 700; padding: 3px 8px; border-radius: 6px; margin-bottom: 6px; }
    h2 { margin: 0 0 6px; font-size: 17px; }
    p { margin: 0 0 10px; color: #94A3B8; font-size: 13px; }
    .meta { display: flex; justify-content: space-between; font-size: 12px; color: #CBD5E1; margin-bottom: 12px; }
    button { width: 100%; background: #00DFAA; color: #00281E; border: 0; border-radius: 11px; padding: 11px; font-weight: 800; font-size: 14px; cursor: pointer; }
    button:active { opacity: 0.85; }
    .nav { position: fixed; left: 0; right: 0; bottom: 0; background: #111827; border-top: 1px solid #1F2937; display: flex; }
    .nav button { flex: 1; background: transparent; color: #94A3B8; border-radius: 0; padding: 14px 4px; font-size: 13px; font-weight: 700; }
    .nav button.active { color: #00DFAA; border-top: 2px solid #00DFAA; }
  </style>
</head>
<body>
  <div class="topbar">
    <div class="brand">ARENA PRO</div>
    <div class="wallet" id="walletChip">৳ 500</div>
  </div>

  <div id="tab-matches" class="page active">
    <div class="card">
      <span class="badge">LIVE • SQUAD</span>
      <h2>Bermuda Classic Cup #42</h2>
      <p>Entry ৳50 • Prize Pool ৳2,000 • Per Kill ৳20</p>
      <div class="meta"><span>Slots: 36/48</span><span>Starts: 8:30 PM</span></div>
      <button onclick="joinMatch('Bermuda Classic Cup #42', 50)">Join Match (৳50)</button>
    </div>
    <div class="card">
      <span class="badge">SOLO • CLASH</span>
      <h2>Evening Knockout #19</h2>
      <p>Entry ৳30 • Winner ৳900</p>
      <div class="meta"><span>Slots: 22/32</span><span>Starts: 9:15 PM</span></div>
      <button onclick="joinMatch('Evening Knockout #19', 30)">Join Match (৳30)</button>
    </div>
  </div>

  <div id="tab-joined" class="page">
    <div class="card">
      <h2>My Joined Matches</h2>
      <p id="joinedList">No matches joined yet. Tap Join Match from Home!</p>
    </div>
  </div>

  <div id="tab-profile" class="page">
    <div class="card">
      <h2>Player Profile</h2>
      <p>Saved Balance: <strong id="profBal">৳ 500</strong></p>
      <button onclick="addCoins()">Add ৳100 Demo Coin</button>
    </div>
  </div>

  <div class="nav">
    <button id="nav-matches" class="active" onclick="openTab('matches')">Matches</button>
    <button id="nav-joined" onclick="openTab('joined')">Joined</button>
    <button id="nav-profile" onclick="openTab('profile')">Wallet</button>
  </div>

  <script>
    let balance = parseInt(localStorage.getItem('arena_bal') || '500', 10);
    let joined = JSON.parse(localStorage.getItem('arena_joined') || '[]');
    function syncUi() {
      document.getElementById('walletChip').innerText = '৳ ' + balance;
      document.getElementById('profBal').innerText = '৳ ' + balance;
      document.getElementById('joinedList').innerText = joined.length ? joined.join('\n• ') : 'No matches joined yet.';
    }
    function openTab(name) {
      document.querySelectorAll('.page').forEach(el => el.classList.remove('active'));
      document.querySelectorAll('.nav button').forEach(el => el.classList.remove('active'));
      document.getElementById('tab-' + name).classList.add('active');
      document.getElementById('nav-' + name).classList.add('active');
    }
    function joinMatch(title, fee) {
      if (balance < fee) { alert('Insufficient balance!'); return; }
      balance -= fee;
      joined.push(title + ' (৳' + fee + ')');
      localStorage.setItem('arena_bal', String(balance));
      localStorage.setItem('arena_joined', JSON.stringify(joined));
      syncUi();
      if (window.HopeNative) HopeNative.toast('Joined ' + title + '!');
      else alert('Joined ' + title);
    }
    function addCoins() {
      balance += 100;
      localStorage.setItem('arena_bal', String(balance));
      syncUi();
    }
    syncUi();
  </script>
</body>
</html>
            """.trimIndent()
        ),
        StarterTemplate(
            id = "blank_native",
            titleEn = "Faysal Native HTML Starter",
            titleBn = "ফয়সাল নেটিভ HTML স্টার্টার",
            subtitleEn = "Exact HTML5 template with native bridge hooks, responsive cards & bottom nav.",
            subtitleBn = "নেটিভ ব্রিজ বাটন, কার্ড, ইনপুট ও ন্যাভিগেশনসহ HTML5 টেমপ্লেট।",
            defaultAppName = "Native Starter",
            defaultPackageName = "com.faysalnative.starter",
            accentColorHex = 0xFF00DFAA,
            recommendedPermissions = setOf("INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS", "VIBRATE"),
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = SourceLanguage.HTML,
            htmlContent = starterHtmlDefault
        ),
        StarterTemplate(
            id = "php_dynamic_store",
            titleEn = "PHP Dynamic Store App",
            titleBn = "PHP ডাইনামিক শপ অ্যাপ",
            subtitleEn = "Runs embedded PHP variables, foreach catalog loops & date() with full CSS styling.",
            subtitleBn = "অ্যাপের ভেতরেই সরাসরি PHP ভেরিয়েবল ও লুপ চালিয়ে সুন্দর শপ অ্যাপ তৈরি করুন।",
            defaultAppName = "PHP Bazar",
            defaultPackageName = "com.faysalnative.phpbazar",
            accentColorHex = 0xFF38BDF8,
            recommendedPermissions = setOf("INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS", "VIBRATE"),
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = SourceLanguage.PHP_HYBRID,
            htmlContent = """
<?php
  ${'$'}storeName = "PHP Native Bazar";
  ${'$'}today = date("Y-m-d");
  ${'$'}offers = ["Wireless Earbuds — ৳1,490", "Smart Fitness Band — ৳2,150", "Fast GaN Charger — ৳950"];
?>
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title><?= ${'$'}storeName ?></title>
  <style>
    * { box-sizing: border-box; }
    body { font-family: system-ui, sans-serif; background: #0B1120; color: #F1F5F9; margin: 0; padding: 16px 16px 78px; }
    header, .card, ul { background: #131C31; border: 1px solid #24324D; border-radius: 16px; padding: 16px; margin-bottom: 14px; }
    h1 { color: #38BDF8; margin: 0 0 6px; font-size: 22px; }
    h2 { margin: 0 0 6px; font-size: 17px; }
    p { color: #94A3B8; font-size: 14px; margin: 0 0 12px; }
    button { width: 100%; background: #38BDF8; color: #041E2B; border: 0; border-radius: 12px; padding: 11px; font-weight: 700; }
    ul { padding-left: 28px; line-height: 1.9; color: #CBD5E1; }
    nav { position: fixed; left: 0; right: 0; bottom: 0; background: #0F172A; border-top: 1px solid #24324D; display: flex; justify-content: space-around; padding: 12px; }
    nav a { color: #38BDF8; text-decoration: none; font-weight: 600; font-size: 13px; }
  </style>
</head>
<body>
  <header>
    <h1><?= ${'$'}storeName ?></h1>
    <p>Live PHP Catalog • Updated <?= ${'$'}today ?></p>
    <button onclick="if(window.HopeNative) HopeNative.notify('PHP Store', 'Flash sale active today!')">Check Offers</button>
  </header>
  <nav>
    <a href="#catalog">Catalog</a>
    <a href="#cart">Cart</a>
    <a href="#orders">Orders</a>
  </nav>
  <section class="card">
    <h2>Featured PHP Items</h2>
    <p>Rendered dynamically from PHP array inside your secured Android APK.</p>
    <button onclick="if(window.HopeNative) HopeNative.vibrate(90)">Add Promo Item</button>
  </section>
  <ul>
    <?php foreach (${'$'}offers as ${'$'}item) { echo "<li>" . ${'$'}item . "</li>"; } ?>
  </ul>
</body>
</html>
            """.trimIndent()
        ),
        StarterTemplate(
            id = "php_portal_bridge",
            titleEn = "PHP Business Portal & API",
            titleBn = "PHP বিজনেস পোর্টাল ও API",
            subtitleEn = "Hybrid PHP + HTML dashboard with encrypted payload and native device telemetry.",
            subtitleBn = "এনক্রিপ্টেড PHP + HTML ড্যাশবোর্ড ও নেটিভ ডিভাইস ব্রিজ।",
            defaultAppName = "PHP Portal",
            defaultPackageName = "com.faysalnative.phpportal",
            accentColorHex = 0xFF7C8CFF,
            recommendedPermissions = setOf("INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS", "VIBRATE", "CAMERA"),
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = SourceLanguage.PHP_HYBRID,
            htmlContent = """
<?php
  ${'$'}portalTitle = "Enterprise PHP Portal";
  ${'$'}year = date("Y");
?>
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title><?= ${'$'}portalTitle ?></title>
  <style>
    * { box-sizing: border-box; }
    body { font-family: system-ui, sans-serif; background: #0f172a; color: #f8fafc; padding: 18px; margin: 0; }
    .card { background: #1e293b; border-radius: 14px; padding: 16px; margin-bottom: 14px; border: 1px solid #334155; }
    h1 { color: #7c8cff; font-size: 21px; margin: 0 0 6px; }
    input { width: 100%; background: #0f172a; border: 1px solid #334155; color: #f8fafc; border-radius: 10px; padding: 10px 12px; margin: 8px 0; }
    button { background: #00dfaa; color: #00281e; border: 0; border-radius: 10px; padding: 11px; font-weight: 700; width: 100%; margin-top: 8px; }
  </style>
</head>
<body>
  <header class="card">
    <h1><?= ${'$'}portalTitle ?></h1>
    <p>Protected PHP Runtime • © <?= ${'$'}year ?></p>
    <button onclick="if(window.HopeNative) HopeNative.notify('PHP Portal', 'Connected securely!')">Test Native Alert</button>
  </header>
  <section class="card">
    <h2>Quick Member Login</h2>
    <input type="text" name="Member ID" placeholder="Enter member ID..." />
    <button onclick="if(window.HopeNative) HopeNative.vibrate(100)">Verify Session</button>
  </section>
</body>
</html>
            """.trimIndent()
        ),
        StarterTemplate(
            id = "smart_shop",
            titleEn = "SmartShop Commerce",
            titleBn = "স্মার্টশপ ই-কমার্স",
            subtitleEn = "Product showcase cards, search input, cart action & notification alerts.",
            subtitleBn = "প্রোডাক্ট কার্ড, সার্চ বক্স, অর্ডার অ্যালার্টসহ ই-কমার্স অ্যাপ।",
            defaultAppName = "SmartShop",
            defaultPackageName = "com.store.smartshop",
            accentColorHex = 0xFF7C8CFF,
            recommendedPermissions = setOf("INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS", "VIBRATE", "CAMERA"),
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = SourceLanguage.HTML,
            htmlContent = """
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <meta name="theme-color" content="#7C8CFF" />
  <title>SmartShop Store</title>
  <style>
    * { box-sizing: border-box; }
    body { font-family: system-ui, sans-serif; background: #0B0F19; color: #F8FAFC; margin: 0; padding: 16px 16px 80px; }
    header { background: linear-gradient(135deg, rgba(124,140,255,0.22), #151B2E); border: 1px solid rgba(124,140,255,0.35); border-radius: 18px; padding: 18px; margin-bottom: 14px; }
    .card { background: #151B2E; border: 1px solid #26314A; border-radius: 16px; padding: 16px; margin-bottom: 12px; }
    h1 { margin: 0 0 6px; font-size: 22px; color: #FFFFFF; }
    h2 { margin: 0 0 6px; font-size: 17px; color: #FFFFFF; }
    p { margin: 0 0 12px; color: #94A3B8; font-size: 14px; }
    input { width: 100%; background: #151B2E; border: 1px solid #2E3B59; color: #FFFFFF; border-radius: 12px; padding: 12px; margin-bottom: 12px; }
    button { width: 100%; background: #7C8CFF; color: #FFFFFF; border: 0; border-radius: 12px; padding: 11px; font-weight: 700; }
    nav { position: fixed; left: 0; right: 0; bottom: 0; background: #101626; border-top: 1px solid #26314A; display: flex; justify-content: space-around; padding: 12px; }
    nav a { color: #7C8CFF; text-decoration: none; font-weight: 600; font-size: 13px; }
  </style>
</head>
<body>
  <header>
    <h1>Summer Tech Sale</h1>
    <p>Up to 40% off wireless audio, smartwatches &amp; accessories.</p>
    <button onclick="if(window.HopeNative) HopeNative.notify('Flash Deal!', '40% off coupon applied')">Claim Deal</button>
  </header>
  <nav>
    <a href="#shop">Shop</a>
    <a href="#deals">Deals</a>
    <a href="#orders">Orders</a>
    <a href="#account">Account</a>
  </nav>
  <input type="search" name="Search Products" placeholder="Search headphones, watches..." />
  <section class="card">
    <h2>Studio Buds Pro</h2>
    <p>Active noise cancellation, 36h battery, spatial audio — $79</p>
    <button onclick="if(window.HopeNative) HopeNative.vibrate(80)">Add to Cart</button>
  </section>
  <section class="card">
    <h2>Pulse Watch S3</h2>
    <p>AMOLED display, GPS tracking &amp; heart rate monitor — $129</p>
    <button onclick="if(window.HopeNative) HopeNative.toast('Added Pulse Watch S3')">Quick Buy</button>
  </section>
</body>
</html>
            """.trimIndent()
        ),
        StarterTemplate(
            id = "device_toolkit",
            titleEn = "Hardware & Permission Lab",
            titleBn = "হার্ডওয়্যার ও পারমিশন ল্যাব",
            subtitleEn = "Hybrid Native Bridge template to test Camera, Mic, GPS, Vibration & Notifications.",
            subtitleBn = "ক্যামেরা, মাইক, জিপিএস ও নোটিফিকেশন টেস্ট করার হাইব্রিড ব্রিজ টেমপ্লেট।",
            defaultAppName = "DeviceLab",
            defaultPackageName = "com.tools.devicelab",
            accentColorHex = 0xFFFFB74D,
            recommendedPermissions = setOf(
                "INTERNET", "ACCESS_NETWORK_STATE", "CAMERA", "RECORD_AUDIO",
                "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS", "VIBRATE", "BLUETOOTH_CONNECT"
            ),
            engineMode = RenderEngineMode.HYBRID_BRIDGE,
            sourceLanguage = SourceLanguage.HTML,
            htmlContent = """
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Device Hardware Lab</title>
  <style>
    body { font-family: sans-serif; background: #0f172a; color: #f8fafc; padding: 18px; margin: 0; }
    .card { background: #1e293b; border-radius: 14px; padding: 16px; margin-bottom: 14px; border: 1px solid #334155; }
    h1 { color: #ffb74d; font-size: 22px; margin: 0 0 6px; }
    p { color: #cbd5e1; font-size: 14px; line-height: 1.5; }
    button { background: #00dfaa; color: #00281e; border: 0; border-radius: 10px; padding: 11px 16px; font-weight: 700; width: 100%; margin-top: 8px; font-size: 14px; }
  </style>
</head>
<body>
  <header class="card">
    <h1>Native Bridge Tester</h1>
    <p>Runs your HTML inside Android with real native device APIs and runtime permissions.</p>
    <button onclick="if(window.HopeNative) HopeNative.vibrate(150)">Test Haptic Vibrate</button>
  </header>
  <section class="card">
    <h2>Live Push Notification</h2>
    <p>Triggers a genuine Android notification channel alert.</p>
    <button onclick="if(window.HopeNative) HopeNative.notify('Faysal Native Bridge', 'Native notification works!')">Send Notification</button>
  </section>
  <section class="card">
    <h2>Device Telemetry</h2>
    <p id="device-out">Tap below to read Android device &amp; network info.</p>
    <button onclick="if(window.HopeNative){ document.getElementById('device-out').innerText = HopeNative.getDeviceInfo(); }">Read Device Info</button>
  </section>
</body>
</html>
            """.trimIndent()
        )
    )
}
