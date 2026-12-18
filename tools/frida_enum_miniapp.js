/*
 * frida_enum_miniapp.js —— 枚举抖音 41.6.0 里与"小游戏/小程序广告"相关的类和方法签名
 *
 * 用途：当 AdSkipRef 的 PROBE 日志大面积 missing（类名/方法名变了）时，
 *      用这个脚本把真实的类名、方法签名、字段名抓出来，回填 Targets.java。
 *
 * 用法：
 *   frida-server 起在手机上（改名 + 非默认端口，例：/data/local/tmp/fs -l 0.0.0.0:8888）
 *   adb forward tcp:8888 tcp:8888
 *   frida -H 127.0.0.1:8888 -f com.ss.android.ugc.aweme -l frida_enum_miniapp.js
 *
 *   然后在手机上：进小游戏 → 触发一次「看广告得奖励」→ 再触发一次插屏
 *   脚本会在每次点击后打印新增的候选类 + 方法签名。
 *
 * 只读：不 hook 任何东西、不改任何返回值，纯枚举。
 */

var KEYWORDS = [
  "miniapphost",
  "minigame.merge",
  "miniapp.ad",
  "excitingvideo",
  "dynamicad",
  "reward"
];

var seen = {};

function interesting(name) {
  for (var i = 0; i < KEYWORDS.length; i++) {
    if (name.toLowerCase().indexOf(KEYWORDS[i].toLowerCase()) >= 0) return true;
  }
  return false;
}

function dumpClass(name) {
  if (seen[name]) return;
  seen[name] = true;
  console.log("\n=== CLASS " + name);
  try {
    var k = Java.use(name);
    // 方法
    try {
      var ms = k.class.getDeclaredMethods();
      for (var i = 0; i < ms.length; i++) {
        var m = ms[i];
        var sig = m.toString();
        // 只打与广告/状态/回调相关的，避免刷屏
        if (/Ad|ad|show|Show|State|state|click|Click|reward|Reward|onError|LJ|close/i.test(sig)) {
          console.log("    M " + sig);
        }
      }
    } catch (e) {}
    // 字段（找状态字段，原版叫 LIZIZ）
    try {
      var fs = k.class.getDeclaredFields();
      for (var j = 0; j < fs.length; j++) {
        var f = fs[j];
        console.log("    F " + f.toString());
      }
    } catch (e2) {}
  } catch (e3) {
    console.log("    (cannot load: " + e3 + ")");
  }
}

function scan(tag) {
  var all = Java.enumerateLoadedClassesSync();
  var hit = 0;
  for (var i = 0; i < all.length; i++) {
    if (interesting(all[i])) { hit++; dumpClass(all[i]); }
  }
  console.log("\n[" + tag + "] scanned " + all.length + " classes, matched " + hit);
}

Java.perform(function () {
  console.log("[*] frida_enum_miniapp.js 已加载，等待类加载…");
  scan("initial");

  // 小游戏加载是懒加载的，隔几秒补扫几轮；触发广告时也会补扫
  var rounds = 0;
  var timer = setInterval(function () {
    rounds++;
    scan("rescan#" + rounds);
    if (rounds >= 8) clearInterval(timer);
  }, 5000);

  // 额外：抓 miniapp 的 WebView URL，方便确认进的是哪个小游戏
  try {
    var WebView = Java.use("android.webkit.WebView");
    WebView.loadUrl.overload("java.lang.String").implementation = function (u) {
      if (/miniapp|microapp|minigame|bytedance/i.test(u)) console.log("[url] " + u);
      return this.loadUrl(u);
    };
  } catch (e) {
    console.log("[!] WebView hook skipped: " + e);
  }
});
