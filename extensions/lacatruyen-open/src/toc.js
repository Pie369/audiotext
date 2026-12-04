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

function normalizeToHost(u) {
    var host = getHost();
    if (!u) return host;
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, host);
    return host + (u.indexOf("/") === 0 ? u : "/" + u);
}

// ── Pure ES5 CryptoJS-compatible AES-256-CBC (Salted__ + EVP_BytesToKey MD5) ──
var _B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
function b64Encode(bytes) {
    var out = "", i = 0, len = bytes.length;
    while (i < len) {
        var b0 = bytes[i++] & 255;
        var has1 = i < len, b1 = has1 ? (bytes[i++] & 255) : 0;
        var has2 = i < len, b2 = has2 ? (bytes[i++] & 255) : 0;
        out += _B64.charAt(b0 >> 2);
        out += _B64.charAt(((b0 & 3) << 4) | (b1 >> 4));
        out += has1 ? _B64.charAt(((b1 & 15) << 2) | (b2 >> 6)) : "=";
        out += has2 ? _B64.charAt(b2 & 63) : "=";
    }
    return out;
}
function b64Decode(str) {
    str = str.replace(/[^A-Za-z0-9+\/]/g, "");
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
        if (w.length % 32 === 0) {
            t = [_SBOX[t[1]] ^ _RCON[rconIdx++], _SBOX[t[2]], _SBOX[t[3]], _SBOX[t[0]]];
        } else if (w.length % 32 === 16) {
            t = [_SBOX[t[0]], _SBOX[t[1]], _SBOX[t[2]], _SBOX[t[3]]];
        }
        for (var i = 0; i < 4; i++) w.push(w[w.length - 32] ^ t[i]);
    }
    return w;
}
function aesEncBlock(inp, rk) {
    var s = inp.slice();
    for (var i = 0; i < 16; i++) s[i] ^= rk[i];
    for (var r = 1; r <= 14; r++) {
        for (var i = 0; i < 16; i++) s[i] = _SBOX[s[i]];
        var t = s.slice();
        s[1]=t[5]; s[5]=t[9]; s[9]=t[13]; s[13]=t[1];
        s[2]=t[10]; s[6]=t[14]; s[10]=t[2]; s[14]=t[6];
        s[3]=t[15]; s[7]=t[3]; s[11]=t[7]; s[15]=t[11];
        if (r < 14) {
            for (var c = 0; c < 4; c++) {
                var i = c * 4, a0 = s[i], a1 = s[i+1], a2 = s[i+2], a3 = s[i+3];
                s[i]   = xtime(a0) ^ xtime(a1) ^ a1 ^ a2 ^ a3;
                s[i+1] = a0 ^ xtime(a1) ^ xtime(a2) ^ a2 ^ a3;
                s[i+2] = a0 ^ a1 ^ xtime(a2) ^ xtime(a3) ^ a3;
                s[i+3] = xtime(a0) ^ a0 ^ a1 ^ a2 ^ xtime(a3);
            }
        }
        var ro = r * 16;
        for (var i = 0; i < 16; i++) s[i] ^= rk[ro + i];
    }
    return s;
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

// Tăng tốc phần cứng AES-NI trên Windows JVM (nhanh gấp 50 lần: ~1ms thay vì 4s), tự fallback JS thuần trên iOS QuickJS!
function tryJavaAesEncrypt(plain, pass) {
    try {
        if (typeof java === "undefined" || typeof javax === "undefined") return null;
        var salt = java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE, 8);
        new java.security.SecureRandom().nextBytes(salt);
        var pw = new java.lang.String(plain ? pass : pass).getBytes("UTF-8");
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
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
        var ct = cipher.doFinal(new java.lang.String(String(plain)).getBytes("UTF-8"));
        var header = new java.lang.String("Salted__").getBytes("US-ASCII");
        var out = java.lang.reflect.Array.newInstance(java.lang.Byte.TYPE, 16 + ct.length);
        java.lang.System.arraycopy(header, 0, out, 0, 8);
        java.lang.System.arraycopy(salt, 0, out, 8, 8);
        java.lang.System.arraycopy(ct, 0, out, 16, ct.length);
        return String(java.util.Base64.getEncoder().encodeToString(out));
    } catch (e) {
        return null;
    }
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

function aesSaltedEncrypt(plain, pass) {
    var fast = tryJavaAesEncrypt(plain, pass);
    if (fast !== null) return fast;
    var salt = [];
    for (var i = 0; i < 8; i++) salt.push(Math.floor(Math.random() * 256));
    var kv = evpKdf(strToUtf8(pass), salt);
    var rk = aesExpandKey256(kv.key);
    var pt = strToUtf8(plain);
    var pad = 16 - (pt.length % 16);
    for (var i = 0; i < pad; i++) pt.push(pad);
    var prev = kv.iv.slice(), ct = [];
    for (var off = 0; off < pt.length; off += 16) {
        var blk = [];
        for (var j = 0; j < 16; j++) blk.push(pt[off + j] ^ prev[j]);
        prev = aesEncBlock(blk, rk);
        for (var j = 0; j < 16; j++) ct.push(prev[j]);
    }
    return b64Encode([83,97,108,116,101,100,95,95].concat(salt).concat(ct));
}
function aesSaltedDecrypt(b64, pass) {
    var fast = tryJavaAesDecrypt(b64, pass);
    if (fast !== null) return fast;
    var raw = b64Decode(b64);
    if (raw.length < 32) return "";
    var salt = raw.slice(8, 16), ct = raw.slice(16);
    var kv = evpKdf(strToUtf8(pass), salt);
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
}

var LACA_KEY = "T5Vv41K5zJBHhtODBnOTdrl3shZVEPqzb16Hzfuh4J5tWrb0";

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

function execute(url) {
    var mirrors = getMirrors();
    var rel = pathOf(url);
    var res = null, host = mirrors[0], target = host + rel, lastStatus = 0;
    for (var m = 0; m < mirrors.length; m++) {
        var candidate = mirrors[m];
        var r = fetch(candidate + rel, { headers: { "Referer": candidate + "/" } });
        if (r.ok) { res = r; host = candidate; target = candidate + rel; break; }
        lastStatus = r.status;
    }
    if (!res) return Response.error("Không tải được trang truyện trên La Cà Truyện (HTTP " + lastStatus + ").");
    var doc = res.html();
    var nextEl = doc.select("script#__NEXT_DATA__").first();
    if (!nextEl) return Response.error("Không tìm thấy dữ liệu __NEXT_DATA__ trên La Cà Truyện.");
    var nextData = JSON.parse(nextEl.html());
    var story = nextData && nextData.props && nextData.props.pageProps && nextData.props.pageProps.story;
    if (!story || !story.id) return Response.error("Không tìm thấy mã truyện trên La Cà Truyện.");

    var storyId = String(story.id);
    var perPage = 500;
    var list = [];
    var seen = {};
    var apiHosts = [host];
    for (var ah = 0; ah < mirrors.length; ah++) {
        if (apiHosts.indexOf(mirrors[ah]) === -1) apiHosts.push(mirrors[ah]);
    }
    for (var page = 1; page <= 20; page++) {
        var payload = JSON.stringify({
            id_story: aesSaltedEncrypt(storyId, LACA_KEY),
            page: aesSaltedEncrypt(String(page), LACA_KEY),
            items_per_page: aesSaltedEncrypt(String(perPage), LACA_KEY),
            order: aesSaltedEncrypt("ASC", LACA_KEY)
        });
        var apiRes = null;
        var apiStatus = 0;
        for (var hi = 0; hi < apiHosts.length; hi++) {
            var hCand = apiHosts[hi];
            var tryRes = fetch(hCand + "/api/chapters/list-chapters", {
                method: "POST",
                headers: {
                    "Content-Type": "application/json",
                    "Referer": hCand + rel,
                    "Origin": hCand
                },
                body: payload
            });
            if (tryRes.ok) {
                var parsedTry = null;
                try { parsedTry = tryRes.json(); } catch (e) {}
                if (parsedTry && parsedTry.data) {
                    apiRes = parsedTry;
                    host = hCand;
                    apiHosts = [hCand];
                    break;
                }
            }
            apiStatus = tryRes.status;
        }
        if (!apiRes) {
            if (list.length === 0) return Response.error("Lỗi tải danh sách chương La Cà Truyện (HTTP " + apiStatus + ").");
            break;
        }
        var decoded = aesSaltedDecrypt(apiRes.data, LACA_KEY);
        if (!decoded) break;
        var arr = JSON.parse(decoded);
        if (!arr || !arr.length) break;
        for (var i = 0; i < arr.length; i++) {
            var ch = arr[i];
            if (!ch || !ch.slug || seen[ch.slug]) continue;
            seen[ch.slug] = true;
            list.push({
                name: ch.title || ("Chương " + (ch.chapter_order || (list.length + 1))),
                url: host + "/chapter/" + ch.slug,
                host: host
            });
        }
        if (arr.length < perPage) break;
    }
    return Response.success(list);
}
