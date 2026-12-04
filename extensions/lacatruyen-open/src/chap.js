function getHost() {
    var h = "";
    try { if (typeof BASE_HOST !== "undefined" && BASE_HOST) h = String(BASE_HOST); } catch (e) {}
    if (!h) { try { if (typeof localConfig !== "undefined") h = localConfig.getItem("BASE_HOST") || ""; } catch (e) {} }
    if (!h) { try { if (typeof BASE_URL !== "undefined" && BASE_URL) h = String(BASE_URL); } catch (e) {} }
    if (!h) h = "https://lacatruyen.space";
    h = h.trim().replace(/\/+$/, "");
    if (h.indexOf("http") !== 0) h = "https://" + h;
    return h;
}

function getCookie() {
    var c = "";
    try { if (typeof COOKIE !== "undefined" && COOKIE) c = String(COOKIE); } catch (e) {}
    if (!c) { try { if (typeof localConfig !== "undefined") c = localConfig.getItem("COOKIE") || ""; } catch (e) {} }
    c = c.replace(/[\r\n]+/g, " ").trim();
    c = c.replace(/^cookie\s*:\s*/i, "").trim();
    if ((c.charAt(0) === '"' && c.charAt(c.length - 1) === '"') || (c.charAt(0) === "'" && c.charAt(c.length - 1) === "'")) {
        c = c.substring(1, c.length - 1).trim();
    }
    // Nếu người dùng dán riêng chuỗi JWT (eyJ...) mà quên tiền tố token= thì tự thêm
    if (c && c.indexOf("=") === -1 && c.indexOf("eyJ") === 0) {
        c = "token=" + c;
    }
    return c;
}

function getMirrors() {
    var primary = getHost();
    var oldDomains = { "https://lacatruyen.email": 1, "https://lacatruyen.live": 1, "https://lacatruyen.homes": 1, "https://lacatruyen.vip": 1 };
    var all = oldDomains[primary]
        ? ["https://lacatruyen.space", primary, "https://lacatruyen.email", "https://lacatruyen.live", "https://lacatruyen.homes", "https://lacatruyen.vip"]
        : [primary, "https://lacatruyen.space", "https://lacatruyen.email", "https://lacatruyen.live", "https://lacatruyen.homes", "https://lacatruyen.vip"];
    var out = [], seen = {};
    for (var i = 0; i < all.length; i++) {
        var u = all[i].replace(/\/+$/, "");
        if (!seen[u]) { seen[u] = true; out.push(u); }
    }
    return out;
}

function detectCanonicalHost(doc, fallbackHost) {
    try {
        var canon = doc.select("link[rel='canonical']").attr("href") || doc.select("meta[property='og:url']").attr("content") || "";
        var m = canon.match(/^(https?:\/\/[^\/]+)/i);
        if (m && m[1]) return m[1].replace(/\/+$/, "");
    } catch (e) {}
    return fallbackHost;
}

function pathOf(u) {
    if (!u) return "/";
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, "") || "/";
    return u.indexOf("/") === 0 ? u : "/" + u;
}

// ── AES-256-CBC (Salted__ + EVP_BytesToKey MD5) giống toc.js — nhanh trên JVM, thuần ES5 trên iOS ──
var _B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
function b64Decode(str) {
    str = String(str || "").replace(/[^A-Za-z0-9+\/]/g, "");
    var out = [], i = 0, len = str.length;
    while (i < len) {
        var c0 = _B64.indexOf(str.charAt(i++));
        var c1 = _B64.indexOf(str.charAt(i++));
        var c2 = i < len ? _B64.indexOf(str.charAt(i++)) : -1;
        var c3 = i < len ? _B64.indexOf(str.charAt(i++)) : -1;
        out.push((c0 << 2) | (c1 >> 4));
        if (c2 >= 0) out.push(((c1 & 15) << 4) | (c2 >> 2));
        if (c3 >= 0) out.push(((c2 & 3) << 6) | c3);
    }
    return out;
}
function strToUtf8(s) {
    var out = [];
    for (var i = 0; i < s.length; i++) {
        var c = s.charCodeAt(i);
        if (c < 128) out.push(c);
        else if (c < 2048) { out.push(192 | (c >> 6)); out.push(128 | (c & 63)); }
        else if (c >= 0xD800 && c <= 0xDBFF && i + 1 < s.length) {
            var c2 = s.charCodeAt(++i);
            var cp = 0x10000 + (((c & 0x3FF) << 10) | (c2 & 0x3FF));
            out.push(240 | (cp >> 18)); out.push(128 | ((cp >> 12) & 63));
            out.push(128 | ((cp >> 6) & 63)); out.push(128 | (cp & 63));
        } else {
            out.push(224 | (c >> 12)); out.push(128 | ((c >> 6) & 63)); out.push(128 | (c & 63));
        }
    }
    return out;
}
function utf8ToStr(bytes) {
    var out = "", i = 0, len = bytes.length;
    while (i < len) {
        var c = bytes[i++];
        if (c < 128) out += String.fromCharCode(c);
        else if ((c & 0xE0) === 0xC0) out += String.fromCharCode(((c & 0x1F) << 6) | (bytes[i++] & 0x3F));
        else if ((c & 0xF0) === 0xE0) out += String.fromCharCode(((c & 0x0F) << 12) | ((bytes[i++] & 0x3F) << 6) | (bytes[i++] & 0x3F));
        else {
            var cp = (((c & 0x07) << 18) | ((bytes[i++] & 0x3F) << 12) | ((bytes[i++] & 0x3F) << 6) | (bytes[i++] & 0x3F)) - 0x10000;
            out += String.fromCharCode(0xD800 + (cp >> 10), 0xDC00 + (cp & 0x3FF));
        }
    }
    return out;
}
function md5Bytes(msg) {
    var s = [7,12,17,22,7,12,17,22,7,12,17,22,7,12,17,22,5,9,14,20,5,9,14,20,5,9,14,20,5,9,14,20,
             4,11,16,23,4,11,16,23,4,11,16,23,4,11,16,23,6,10,15,21,6,10,15,21,6,10,15,21,6,10,15,21];
    var K = [];
    for (var i = 0; i < 64; i++) K[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 4294967296) >>> 0;
    var b = msg.slice(), origBits = b.length * 8;
    b.push(0x80);
    while ((b.length % 64) !== 56) b.push(0);
    for (var i = 0; i < 4; i++) b.push((origBits >>> (i * 8)) & 255);
    for (var i = 0; i < 4; i++) b.push(0);
    var a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
    for (var off = 0; off < b.length; off += 64) {
        var M = [];
        for (var j = 0; j < 16; j++) {
            var p = off + j * 4;
            M[j] = (b[p] | (b[p+1] << 8) | (b[p+2] << 16) | (b[p+3] << 24)) >>> 0;
        }
        var A = a0, B = b0, C = c0, D = d0;
        for (var j = 0; j < 64; j++) {
            var F, g;
            if (j < 16) { F = (B & C) | ((~B) & D); g = j; }
            else if (j < 32) { F = (D & B) | ((~D) & C); g = (5 * j + 1) % 16; }
            else if (j < 48) { F = B ^ C ^ D; g = (3 * j + 5) % 16; }
            else { F = C ^ (B | (~D)); g = (7 * j) % 16; }
            var tmp = (A + F + K[j] + M[g]) >>> 0;
            A = D; D = C; C = B;
            B = (B + ((tmp << s[j]) | (tmp >>> (32 - s[j])))) >>> 0;
        }
        a0 = (a0 + A) >>> 0; b0 = (b0 + B) >>> 0; c0 = (c0 + C) >>> 0; d0 = (d0 + D) >>> 0;
    }
    var out = [], ws = [a0, b0, c0, d0];
    for (var i = 0; i < 4; i++) for (var j = 0; j < 4; j++) out.push((ws[i] >>> (j * 8)) & 255);
    return out;
}
var _SBOX = [
    99,124,119,123,242,107,111,197,48,1,103,43,254,215,171,118,202,130,201,125,250,89,71,240,173,212,162,175,156,164,114,192,
    183,253,147,38,54,63,247,204,52,165,229,241,113,216,49,21,4,199,35,195,24,150,5,154,7,18,128,226,235,39,178,117,
    9,131,44,26,27,110,90,160,82,59,214,179,41,227,47,132,83,209,0,237,32,252,177,91,106,203,190,57,74,76,88,207,
    208,239,170,251,67,77,51,133,69,249,2,127,80,60,159,168,81,163,64,143,146,157,56,245,188,182,218,33,16,255,243,210,
    205,12,19,236,95,151,68,23,196,167,126,61,100,93,25,115,96,129,79,220,34,42,144,136,70,238,184,20,222,94,11,219,
    224,50,58,10,73,6,36,92,194,211,172,98,145,149,228,121,231,200,55,109,141,213,78,169,108,86,244,234,101,122,174,8,
    186,120,37,46,28,166,180,198,232,221,116,31,75,189,139,138,112,62,181,102,72,3,246,14,97,53,87,185,134,193,29,158,
    225,248,152,17,105,217,142,148,155,30,135,233,206,85,40,223,140,161,137,13,191,230,66,104,65,153,45,15,176,84,187,22
];
var _INV_SBOX = [];
for (var _si = 0; _si < 256; _si++) _INV_SBOX[_SBOX[_si]] = _si;
var _RCON = [0,1,2,4,8,16,32,64,128,27,54];
function xtime(a) { return ((a << 1) ^ ((a & 0x80) ? 0x1b : 0)) & 255; }
function gmul(a, b) {
    var p = 0;
    for (var i = 0; i < 8; i++) {
        if (b & 1) p ^= a;
        a = xtime(a);
        b >>= 1;
    }
    return p;
}
function aesExpandKey256(key) {
    var w = key.slice(), rconIdx = 1;
    while (w.length < 240) {
        var t = w.slice(w.length - 4);
        if (w.length % 32 === 0) t = [_SBOX[t[1]] ^ _RCON[rconIdx++], _SBOX[t[2]], _SBOX[t[3]], _SBOX[t[0]]];
        else if (w.length % 32 === 16) t = [_SBOX[t[0]], _SBOX[t[1]], _SBOX[t[2]], _SBOX[t[3]]];
        for (var i = 0; i < 4; i++) w.push(w[w.length - 32] ^ t[i]);
    }
    return w;
}
function aesDecBlock(inp, rk) {
    var s = inp.slice();
    for (var i = 0; i < 16; i++) s[i] ^= rk[224 + i];
    for (var r = 13; r >= 0; r--) {
        var t = s.slice();
        s[1]=t[13]; s[5]=t[1]; s[9]=t[5]; s[13]=t[9];
        s[2]=t[10]; s[6]=t[14]; s[10]=t[2]; s[14]=t[6];
        s[3]=t[7]; s[7]=t[11]; s[11]=t[15]; s[15]=t[3];
        for (var i = 0; i < 16; i++) s[i] = _INV_SBOX[s[i]];
        var ro = r * 16;
        for (var i = 0; i < 16; i++) s[i] ^= rk[ro + i];
        if (r > 0) {
            for (var c = 0; c < 4; c++) {
                var i = c * 4, a0 = s[i], a1 = s[i+1], a2 = s[i+2], a3 = s[i+3];
                s[i]   = gmul(a0,14) ^ gmul(a1,11) ^ gmul(a2,13) ^ gmul(a3,9);
                s[i+1] = gmul(a0,9)  ^ gmul(a1,14) ^ gmul(a2,11) ^ gmul(a3,13);
                s[i+2] = gmul(a0,13) ^ gmul(a1,9)  ^ gmul(a2,14) ^ gmul(a3,11);
                s[i+3] = gmul(a0,11) ^ gmul(a1,13) ^ gmul(a2,9)  ^ gmul(a3,14);
            }
        }
    }
    return s;
}
function evpKdf(pwBytes, salt) {
    var d1 = md5Bytes(pwBytes.concat(salt));
    var d2 = md5Bytes(d1.concat(pwBytes).concat(salt));
    var d3 = md5Bytes(d2.concat(pwBytes).concat(salt));
    var all = d1.concat(d2).concat(d3);
    return { key: all.slice(0, 32), iv: all.slice(32, 48) };
}
function tryJavaAesDecrypt(b64, pass) {
    try {
        if (typeof java === "undefined" || typeof javax === "undefined") return null;
        var raw = java.util.Base64.getDecoder().decode(String(b64));
        if (raw.length < 32) return "";
        var salt = java.util.Arrays.copyOfRange(raw, 8, 16);
        var ct = java.util.Arrays.copyOfRange(raw, 16, raw.length);
        var pw = new java.lang.String(String(pass)).getBytes("UTF-8");
        var md = java.security.MessageDigest.getInstance("MD5");
        md.update(pw); md.update(salt); var d1 = md.digest();
        md.reset(); md.update(d1); md.update(pw); md.update(salt); var d2 = md.digest();
        md.reset(); md.update(d2); md.update(pw); md.update(salt); var d3 = md.digest();
        var key = java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE, 32);
        var iv = java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE, 16);
        java.lang.System.arraycopy(d1, 0, key, 0, 16);
        java.lang.System.arraycopy(d2, 0, key, 16, 16);
        java.lang.System.arraycopy(d3, 0, iv, 0, 16);
        var cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
        var pt = cipher.doFinal(ct);
        return String(new java.lang.String(pt, "UTF-8"));
    } catch (e) {
        return null;
    }
}
function aesSaltedDecrypt(b64, pass) {
    if (!b64 || !pass) return "";
    var fast = tryJavaAesDecrypt(b64, pass);
    if (fast !== null) return fast;
    try {
        var raw = b64Decode(b64);
        if (raw.length < 32) return "";
        var salt = raw.slice(8, 16), ct = raw.slice(16);
        var kv = evpKdf(strToUtf8(String(pass)), salt);
        var rk = aesExpandKey256(kv.key);
        var prev = kv.iv.slice(), pt = [];
        for (var off = 0; off < ct.length; off += 16) {
            var blk = ct.slice(off, off + 16);
            var dec = aesDecBlock(blk, rk);
            for (var j = 0; j < 16; j++) pt.push(dec[j] ^ prev[j]);
            prev = blk;
        }
        var pad = pt[pt.length - 1];
        if (pad > 0 && pad <= 16) pt = pt.slice(0, pt.length - pad);
        return utf8ToStr(pt);
    } catch (e) {
        return "";
    }
}

var LACA_KEYS = [
    "T5Vv41K5zJBHhtODBnOTdrl3shZVEPqzb16Hzfuh4J5tWrb0",
    "G5sA7dL2K9fV3hQ1Zr8wX6pR0jN4uYtM7iC3vB9oS6xE2qLK-mKasbbZ"
];

function tryDecryptWithKey(pp, baseKey) {
    if (!pp || !pp.chapter || !pp.rs || !pp.ri) return "";
    try {
        var ri = aesSaltedDecrypt(pp.ri, baseKey);
        if (!ri) return "";
        ri = String(ri).trim();

        // pp.rs chỉ chứa 100 khóa ("0".."99"), nhưng server thường random ri >= 100 (vd 101, 270)!
        // Khi ri >= 100, trong JS của web e[ri] === undefined, nên "".concat(e[ri] + comment_count)
        // tạo ra "undefined" + String(comment_count) (vd "undefined[object Object],...").
        // PHẢI giữ đúng undefined thay vì return sớm!
        var rsVal = undefined;
        if (typeof pp.rs === "string") {
            var rsJson = aesSaltedDecrypt(pp.rs, baseKey);
            if (rsJson) {
                var rsObj = JSON.parse(rsJson);
                if (rsObj && rsObj[ri] !== undefined) rsVal = rsObj[ri];
            }
        } else if (pp.rs && pp.rs[ri] !== undefined) {
            var rawRs = String(pp.rs[ri]);
            rsVal = rawRs.indexOf("U2FsdGVk") === 0 ? aesSaltedDecrypt(rawRs, baseKey) : rawRs;
        }

        // Xây dựng các ứng viên outerKey theo đúng tuyệt đối JS của lacatruyen.email:
        // "".concat(e[t] + comment_count)
        var outerKeys = [];
        var cc = pp.comment_count;
        outerKeys.push("" + (rsVal + cc));
        if (cc !== undefined && cc !== null) {
            var ccStr = (cc instanceof Array) ? cc.join(",") : String(cc);
            if (ccStr.indexOf("U2FsdGVk") === 0) {
                var decCc = aesSaltedDecrypt(ccStr, baseKey);
                if (decCc !== "") outerKeys.push("" + (rsVal + String(decCc)));
            }
            outerKeys.push("" + (rsVal + ccStr));
        }
        outerKeys.push(String(rsVal), String(rsVal) + "0");

        // Danh sách ứng viên ciphertext của nội dung chương:
        // Khi đã đăng nhập, La Cà Truyện đặt toàn bộ nội dung chương trong pp.contentEncrypt
        // còn pp.chapter.content giải mã ra chuỗi rỗng "" (để chống cào).
        var contentCandidates = [];
        if (pp.contentEncrypt) contentCandidates.push(String(pp.contentEncrypt));
        if (pp.chapter.content) contentCandidates.push(String(pp.chapter.content));

        var seen = {};
        for (var sIdx = 0; sIdx < outerKeys.length; sIdx++) {
            var outerKey = outerKeys[sIdx];
            if (seen[outerKey]) continue;
            seen[outerKey] = true;

            // Cơ chế chính thức của lacatruyen.email (verified từ chapter/[slug].js):
            //   1) R.decryptObjectWithKey(chapter, outerKey) -> giải mã chapter.key_encrypt lần 1 ra step1Key
            //   2) R.decryptWithKey(step1Key, outerKey)      -> giải mã lần 2 ra innerKey (vd "8109")
            //   3) e7.PF(contentEncrypt, innerKey)           -> giải mã toàn bộ nội dung chương HTML!
            if (pp.chapter.key_encrypt) {
                var keyCandidates = [];
                var step1Key = aesSaltedDecrypt(pp.chapter.key_encrypt, outerKey);
                if (step1Key) {
                    if (step1Key.indexOf("U2FsdGVk") === 0) {
                        var step2Key = aesSaltedDecrypt(step1Key, outerKey);
                        if (step2Key) keyCandidates.push(step2Key);
                    }
                    keyCandidates.push(step1Key);
                }
                for (var ki = 0; ki < keyCandidates.length; ki++) {
                    var innerKey = keyCandidates[ki];
                    for (var ci = 0; ci < contentCandidates.length; ci++) {
                        var full = aesSaltedDecrypt(contentCandidates[ci], innerKey);
                        if (full && full.trim().length > 40 && full.indexOf("U2FsdGVk") !== 0) {
                            return full;
                        }
                    }
                }
            }

            // Fallback kiểu cũ: giải mã trực tiếp bằng outerKey
            for (var cj = 0; cj < contentCandidates.length; cj++) {
                var direct = aesSaltedDecrypt(contentCandidates[cj], outerKey);
                if (direct && direct.trim().length > 40 && direct.indexOf("U2FsdGVk") !== 0) {
                    return direct;
                }
            }
        }
    } catch (e) {}
    return "";
}

function decryptFullChapter(pp) {
    if (!pp || !pp.chapter) return "";
    // Trường hợp nội dung chương ở dạng plain HTML (không mã hóa Salted__)
    if (pp.chapter.content && String(pp.chapter.content).indexOf("U2FsdGVk") !== 0 && String(pp.chapter.content).trim().length > 40) {
        return String(pp.chapter.content);
    }
    for (var k = 0; k < LACA_KEYS.length; k++) {
        var out = tryDecryptWithKey(pp, LACA_KEYS[k]);
        if (out) return out;
    }
    return "";
}

function execute(url) {
    var mirrors = getMirrors();
    var rel = pathOf(url);
    var cookie = getCookie();
    var res = null, host = mirrors[0], target = host + rel, lastStatus = 0;
    for (var m = 0; m < mirrors.length; m++) {
        var candidate = mirrors[m];
        var hdrs = { "Referer": candidate + "/" };
        if (cookie) hdrs["Cookie"] = cookie;
        var r = fetch(candidate + rel, { headers: hdrs });
        if (r.ok) { res = r; host = candidate; target = candidate + rel; break; }
        lastStatus = r.status;
    }
    if (!res) return Response.error("Không tải được chương từ La Cà Truyện (HTTP " + lastStatus + ").");
    var doc = res.html();

    var nextEl = doc.select("script#__NEXT_DATA__").first();
    if (nextEl) {
        try {
            var nd = JSON.parse(nextEl.html());
            var pp = nd && nd.props && nd.props.pageProps;
            if (pp) {
                // 1. Ưu tiên giải mã TOÀN BỘ nội dung chương (khi chương mở công khai hoặc đã đăng nhập Cookie)
                var fullHtml = decryptFullChapter(pp);
                if (fullHtml && fullHtml.trim().length > 40) {
                    return Response.success(fullHtml);
                }
                // 2. Nếu site chỉ trả đoạn xem trước (chưa đăng nhập / cần gói) → trả preview kèm thông báo rõ ràng
                if (pp.previewHtml && String(pp.previewHtml).trim().length > 40) {
                    var note = "";
                    if (pp.notify === "not_login") {
                        note = "<p><em>[La Cà Truyện chỉ hiển thị đoạn xem trước khi chưa đăng nhập. Hãy đăng nhập trên " + host + ", mở F12 -> Network -> bấm vào 1 request bất kỳ -> copy nguyên dòng Cookie (chứa token=...) dán vào Cài đặt nguồn (⚙) để đọc trọn chương.]</em></p>";
                    } else if (pp.notify === "no_package") {
                        note = "<p><em>[Chương này yêu cầu gói đọc truyện hoặc mở khóa trên " + host + ".]</em></p>";
                    }
                    return Response.success(String(pp.previewHtml) + note);
                }
                if (pp.notify === "no_package") {
                    return Response.error("Chương này yêu cầu mua gói hoặc mở khóa trên " + host + ".");
                }
                if (cookie && pp.notify === "not_login") {
                    return Response.error("Cookie đã dán hết hạn hoặc sai định dạng (thiếu token=...). Hãy đăng nhập lại trên " + host + " và copy lại nguyên giá trị header Cookie từ F12 -> Network.");
                }
            }
        } catch (e) {}
    }

    return Response.error("Không tìm thấy nội dung chương trên La Cà Truyện (" + host + ")." + (cookie ? " Kiểm tra lại Cookie đã dán trong Cài đặt nguồn." : ""));
}
