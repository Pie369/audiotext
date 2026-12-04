@file:Suppress("MatchingDeclarationName")

package dev.haipham22.leechtext.plugin.js.sandbox

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.JsObject
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.binding.toJsObject
import com.fleeksoft.ksoup.Ksoup
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.Http
import dev.haipham22.leechtext.plugin.js.api.LocalStorage
import dev.haipham22.leechtext.plugin.js.loader.LoaderType
import dev.haipham22.leechtext.util.LeechJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * QuickJS actual của JsSandbox (P5.2c) — engine mục tiêu iOS (quickjs-kt).
 *
 * Mỗi sandbox = QuickJS runtime riêng (isolation như Rhino initStandardObjects), limit
 * mirror JsScriptEngine: 30s / 50MB. API vBook install qua native functions + JS prelude
 * (giữ P5.1 slice pattern — boundary crossing chỉ primitives + JSON-ish structures;
 * Kotlin Map sang JS phải [toJsObject] cho property access).
 *
 * ponytail: QuickJS event-loop single-threaded; các op serialize qua dispatcher nội bộ
 * của quickjs-kt — nếu P5.3 thấy contention plugin song song, thêm Mutex ở đây.
 */
actual class JsSandbox internal actual constructor(
    private val log: EngineLogger,
    config: SandboxConfig,
) {
    private val loaderType: LoaderType = requireNotNull(config.loaderType)
    private val baseUrl: String? = config.baseUrl
    private val targetUrl: String? = config.targetUrl
    private val pluginConfig: Map<String, String>? = config.pluginConfig
    private val extraScripts: Map<String, String>? = config.extraScripts
    private val pluginSource: String? = config.pluginSource

    private val storage = LocalStorage(log, pluginSource ?: "default")
    private val quickJs: QuickJs = QuickJs.create(Dispatchers.Default)
    private val domNodes = HashMap<String, com.fleeksoft.ksoup.nodes.Element>()
    private var nextDomId = 1

    private fun registerNode(el: com.fleeksoft.ksoup.nodes.Element): String {
        val id = "n${nextDomId++}"
        domNodes[id] = el
        return id
    }

    init {
        quickJs.memoryLimit = MEMORY_LIMIT_BYTES
        quickJs.evaluationTimeoutMillis = TIMEOUT_MILLIS
        runBlocking { quickJs.installVBookApi() }
        log.add("[VBookSandbox] Created ${loaderType.type} sandbox (QuickJS)")
    }

    actual fun execute(
        script: String,
        scriptName: String,
    ): Boolean = runBlocking {
        try {
            quickJs.evaluate<Any?>(script, filename = scriptName)
            true
        } catch (e: Exception) {
            val errorMsg = e.message ?: e::class.simpleName
            if (errorMsg?.contains("toString") == true) {
                log.add("[VBookSandbox] Suppressed toString() error in $scriptName")
            } else {
                log.add("[VBookSandbox] JavaScript execution error in $scriptName: $errorMsg")
            }
            false
        }
    }

    actual fun callFunction(
        functionName: String,
        vararg args: Any?,
    ): Any? = runBlocking {
        try {
            val argSrc = args.joinToString(",") { jsArgLiteral(it) }
            quickJs.evaluate<Any?>("$functionName($argSrc)", filename = "callFunction")
        } catch (e: Exception) {
            val errorMsg = e.message ?: e::class.simpleName
            log.add("[VBookSandbox] Function call error in $functionName: $errorMsg")
            null
        }
    }

    actual fun close() {
        domNodes.clear()
        quickJs.close()
        log.add("[VBoxSandbox] Closed ${loaderType.type} sandbox")
    }

    /** Serialize arg Kotlin → JS literal (null/String/Number/Boolean/Map/List). */
    private fun jsArgLiteral(arg: Any?): String = when (arg) {
        null -> "null"
        is String -> "\"" + arg.jsEscaped() + "\""
        is Boolean, is Int, is Long, is Double, is Float -> arg.toString()
        else -> jsValueBridgeStringify(arg)
    }

    private fun jsValueBridgeStringify(arg: Any?): String = dev.haipham22.leechtext.plugin.js.api.JsValueBridge.stringify(arg)

    private suspend fun QuickJs.installVBookApi() {
        function("__domParse") { args -> domParse(args) }
        function("__domSelect") { args -> domSelect(args) }
        function("__domStr") { args -> domStr(args) }
        function("__domBool") { args -> domBool(args) }
        function("__htmlClean") { args -> htmlCleanNative(args) }
        function("__httpExecute") { args -> httpExecuteNative(args) }
        function("__consoleLog") { args ->
            log.add(args.getOrNull(0)?.toString() ?: "null")
            null
        }
        function("__lsGet") { args -> storage.getItem(args.getOrNull(0) as? String) }
        function("__lsSet") { args ->
            storage.setItem(args.getOrNull(0) as? String, args.getOrNull(1) as? String)
            null
        }
        function("__lsRemove") { args ->
            storage.removeItem(args.getOrNull(0) as? String)
            null
        }
        function("__sleepMs") { args ->
            val ms = (args.getOrNull(0) as? Number)?.toLong() ?: args.getOrNull(0)?.toString()?.toDoubleOrNull()?.toLong() ?: 0L
            dev.haipham22.leechtext.plugin.js.api.sleepMs(ms)
            null
        }
        function("__loadJsFile") { args -> loadJsFile(args.getOrNull(0) as? String) }
        function("__browserHasLoader") { _ ->
            dev.haipham22.leechtext.plugin.js.api.BrowserSolverBridge.pageLoader != null
        }
        function("__browserLoad") { args ->
            val loader = dev.haipham22.leechtext.plugin.js.api.BrowserSolverBridge.pageLoader ?: return@function null
            val targetUrl = args.getOrNull(0) as? String ?: return@function null
            val readyJs = args.getOrNull(1) as? String
            val timeoutMs =
                (args.getOrNull(2) as? Number)?.toLong()
                    ?: args.getOrNull(2)?.toString()?.toDoubleOrNull()?.toLong()
                    ?: 90_000L
            val cookieHeader = args.getOrNull(3) as? String
            runCatching { loader(targetUrl, readyJs, timeoutMs, cookieHeader) }.getOrNull()
        }
        evaluate<Any?>(vBookPrelude(), filename = "vbook-prelude.js")
    }

    // ---------------- native impls ----------------

    /** Parse HTML thành Ksoup Document sống trong bảng handle String — tránh tuyệt đối lỗi ép kiểu Int/Long/Double của QuickJS! */
    private fun domParse(args: Array<Any?>): String = try {
        val html = args.getOrNull(0) as? String ?: ""
        val baseUri = args.getOrNull(1) as? String ?: ""
        val doc = Ksoup.parse(html, baseUri)
        registerNode(doc)
    } catch (_: Exception) {
        registerNode(Ksoup.parse("", ""))
    }

    /** CSS select trên Ksoup Element thật theo handle String → trả danh sách handle ngăn cách bởi dấu phẩy. */
    private fun domSelect(args: Array<Any?>): String = try {
        val id = args.getOrNull(0)?.toString() ?: return ""
        val selector = args.getOrNull(1) as? String
        val node = domNodes[id]
        if (node == null || selector.isNullOrEmpty()) {
            ""
        } else {
            node.select(selector).joinToString(",") { registerNode(it) }
        }
    } catch (_: Exception) {
        ""
    }

    /** Thao tác trả String trên Ksoup Element thật (text, html, outerHtml, attr, remove, parent, children...). */
    private fun domStr(args: Array<Any?>): String = try {
        val id = args.getOrNull(0)?.toString() ?: return ""
        val op = args.getOrNull(1) as? String ?: return ""
        val arg1 = args.getOrNull(2) as? String
        val arg2 = args.getOrNull(3) as? String
        val el = domNodes[id] ?: return ""
        when (op) {
            "text" -> el.text()
            "ownText" -> el.ownText()
            "html" -> el.html()
            "outerHtml" -> el.outerHtml()
            "title" -> (el as? com.fleeksoft.ksoup.nodes.Document)?.title() ?: ""
            "tagName" -> el.tagName()
            "id" -> el.id()
            "className" -> el.className()
            "attrGet" -> el.attr(arg1 ?: "")
            "attrSet" -> {
                if (!arg1.isNullOrEmpty()) el.attr(arg1, arg2 ?: "")
                ""
            }
            "remove" -> {
                if (el.parent() != null) el.remove()
                ""
            }
            "addClass" -> {
                if (!arg1.isNullOrEmpty()) el.addClass(arg1)
                ""
            }
            "removeClass" -> {
                if (!arg1.isNullOrEmpty()) el.removeClass(arg1)
                ""
            }
            "parent" -> el.parent()?.let { registerNode(it) } ?: ""
            "children" -> el.children().joinToString(",") { registerNode(it) }
            else -> ""
        }
    } catch (_: Exception) {
        ""
    }

    /** Thao tác trả Boolean trên Ksoup Element thật (hasClass). */
    private fun domBool(args: Array<Any?>): Boolean = try {
        val id = args.getOrNull(0)?.toString() ?: return false
        val op = args.getOrNull(1) as? String ?: return false
        val arg1 = args.getOrNull(2) as? String ?: ""
        val el = domNodes[id] ?: return false
        when (op) {
            "hasClass" -> el.hasClass(arg1)
            else -> false
        }
    } catch (_: Exception) {
        false
    }

    /** Html.clean(html, tagsJson) — loại bỏ selector/tag truyền vào (vBook compat). */
    private fun htmlCleanNative(args: Array<Any?>): String = try {
        val html = args.getOrNull(0) as? String ?: ""
        val tagsJson = args.getOrNull(1) as? String
        if (html.isEmpty() || tagsJson.isNullOrBlank()) {
            html
        } else {
            val arr = runCatching { LeechJson.parseToJsonElement(tagsJson) as? kotlinx.serialization.json.JsonArray }.getOrNull()
            val tags: Array<Any?> =
                arr?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }?.toTypedArray()
                    ?: emptyArray()
            dev.haipham22.leechtext.plugin.js.api.Html.clean(html, tags) ?: html
        }
    } catch (_: Exception) {
        args.getOrNull(0) as? String ?: ""
    }

    /** Thực thi HTTP qua common Http (UA + cookie sync + retry 429/503). */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private fun httpExecuteNative(args: Array<Any?>): JsObject = try {
        val method = args.getOrNull(0) as? String ?: "GET"
        val url = args.getOrNull(1) as? String ?: ""
        val headersJson = args.getOrNull(2) as? String ?: "{}"
        val body = args.getOrNull(3) as? String
        val contentType = args.getOrNull(4) as? String

        val headers = HashMap<String, String>()
        runCatching {
            val obj = LeechJson.parseToJsonElement(headersJson) as? kotlinx.serialization.json.JsonObject
            obj?.forEach { (k, v) ->
                val str = (v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: v.toString()
                headers[k] = str
            }
        }

        val result =
            Http.executeSpec(
                method = method,
                url = url,
                headers = headers,
                body = body?.encodeToByteArray(),
                bodyContentType = contentType,
                log = log,
            )
        val bodyBase64 = if (result.body.isEmpty()) "" else kotlin.io.encoding.Base64.encode(result.body)
        mapOf(
            "code" to result.code.toDouble(),
            "message" to result.message,
            "headers" to result.headers.toJsObject(),
            "body" to result.body.decodeToString(),
            "base64" to bodyBase64,
        ).toJsObject()
    } catch (e: Exception) {
        log.add("[QuickJS __httpExecute] failed: ${e.message}")
        mapOf(
            "code" to 0.0,
            "message" to e.message,
            "headers" to emptyMap<String, String>().toJsObject(),
            "body" to "",
            "base64" to "",
        ).toJsObject()
    }

    /** load('config.js') — extraScripts in-memory trước, disk sau (guard + 100KB). */
    private fun loadJsFile(fileName: String?): String? {
        val clean = fileName?.removePrefix("./")?.removePrefix("src/") ?: return null
        if (clean.isEmpty() || !isValidFileName(clean)) return null
        extraScripts?.get(clean)?.let { return it.toVarDeclarations() }
        if (pluginSource.isNullOrEmpty()) return null
        return readPluginSrcFile(clean)
    }

    /** Đọc file từ pluginSource/src với guard path + giới hạn 100KB; null khi lỗi/thiếu. */
    private fun readPluginSrcFile(fileName: String): String? = try {
        if (pluginSource.isNullOrEmpty()) return null
        val file = (pluginSource.toPath() / "src" / fileName)
        val fs = FileSystem.SYSTEM
        val metadata = fs.metadataOrNull(file)
        if (metadata != null && (metadata.size ?: 0L) <= 100L * 1024) {
            fs.read(file) { readUtf8() }.toVarDeclarations()
        } else {
            null
        }
    } catch (e: Exception) {
        log.add("[QuickJS load] failed: ${e.message}")
        null
    }

    /**
     * let/const đầu dòng → var. load() eval qua `(0, eval)` — indirect eval tạo lexical
     * environment riêng, top-level let/const (vd `let BASE_URL` trong config.js) CHẾT ngay
     * sau eval nên script caller thấy "BASE_URL is not defined" (Rhino giữ binding vào
     * scope — khác biệt QuickJS vs Rhino). var bám globalThis → giữ đúng behavior Rhino.
     * ponytail ceiling: regex đầu dòng, không parse AST — const/let trong string literal
     * nhiều dòng có thể false-positive; corpus plugin vbook không có pattern đó.
     */
    private fun String.toVarDeclarations(): String = replace(letConstLineStart) { it.groupValues[1] + "var " + it.groupValues[2] }

    private fun isValidFileName(fileName: String): Boolean = !fileName.contains("..") && !fileName.contains("\\") &&
        !fileName.startsWith("/") && fileName.endsWith(".js") && !fileName.matches(Regex(".*[<>:\"|?*].*"))

    /** Khớp let/const đầu dòng (giữ indent) — dùng cho [String.toVarDeclarations]. */
    private val letConstLineStart = Regex("(?m)^([ \\t]*)(?:let|const)([ \\t]+)")

    /** JS prelude dựng vBook API shape như JsApiSetup (mở rộng P5.1 slice). */
    @Suppress("LongMethod") // JS template — tách file .js khi P5.3 cần iterate
    private fun vBookPrelude(): String =
        """
        (function () {
          function splitIds(raw) {
            if (!raw) return [];
            return String(raw).split(',').filter(function (s) { return s.length > 0; });
          }
          function mkEl(id) {
            return {
              _id: id,
              text: function () { return __domStr(id, 'text'); },
              ownText: function () { return __domStr(id, 'ownText'); },
              html: function () { return __domStr(id, 'html'); },
              outerHtml: function () { return __domStr(id, 'outerHtml'); },
              title: function () { return __domStr(id, 'title'); },
              tagName: function () { return __domStr(id, 'tagName'); },
              hasClass: function (c) { return !!__domBool(id, 'hasClass', c == null ? '' : String(c)); },
              attr: function (k, v) {
                if (v !== undefined) { __domStr(id, 'attrSet', String(k), String(v)); return this; }
                return __domStr(id, 'attrGet', k == null ? '' : String(k));
              },
              select: function (sel) { return mkEls(splitIds(__domSelect(id, sel == null ? '' : String(sel)))); },
              first: function () { return this; },
              last: function () { return this; },
              id: function () { return __domStr(id, 'id'); },
              className: function () { return __domStr(id, 'className'); },
              parent: function () { var pid = __domStr(id, 'parent'); return pid ? mkEl(pid) : null; },
              children: function () { return mkEls(splitIds(__domStr(id, 'children'))); },
              remove: function () { __domStr(id, 'remove'); return this; },
              addClass: function (c) { __domStr(id, 'addClass', c == null ? '' : String(c)); return this; },
              removeClass: function (c) { __domStr(id, 'removeClass', c == null ? '' : String(c)); return this; }
            };
          }
          function mkList(arr) {
            return {
              length: arr.length,
              size: function () { return arr.length; },
              get: function (i) { return (i >= 0 && i < arr.length) ? arr[i] : null; },
              forEach: function (cb) { if (cb) arr.forEach(function (e, i) { cb(e, i); }); },
              map: function (cb) { return mkList(cb ? arr.map(function (e, i) { return cb(e, i); }) : []); },
              filter: function (cb) { return mkList(cb ? arr.filter(function (e, i) { return cb(e, i); }) : []); },
              find: function (cb) { return cb ? arr.find(function (e, i) { return cb(e, i); }) : null; },
              join: function (sep) { return arr.join(sep); },
              first: function () { return arr.length > 0 ? arr[0] : null; },
              last: function () { return arr.length > 0 ? arr[arr.length - 1] : null; }
            };
          }
          function mkEls(ids) {
            var els = (ids || []).map(function (item) { return (typeof item === 'string') ? mkEl(item) : item; });
            return {
              length: els.length,
              size: function () { return els.length; },
              isEmpty: function () { return els.length === 0; },
              get: function (i) { return (i >= 0 && i < els.length) ? els[i] : null; },
              eq: function (i) { return (i >= 0 && i < els.length) ? els[i] : null; },
              first: function () { return els.length > 0 ? els[0] : null; },
              last: function () { return els.length > 0 ? els[els.length - 1] : null; },
              text: function () { return els.map(function (e) { return e.text(); }).join(' '); },
              html: function () { return els.map(function (e) { return e.html(); }).join(' '); },
              outerHtml: function () { return els.map(function (e) { return e.outerHtml(); }).join(' '); },
              attr: function (k, v) {
                if (v !== undefined) { els.forEach(function (e) { e.attr(k, v); }); return this; }
                return els.length > 0 ? els[0].attr(k) : '';
              },
              forEach: function (cb) { if (cb) els.forEach(function (e, i) { cb(e, i); }); },
              each: function (cb) { if (cb) els.forEach(function (e, i) { cb(i, e); }); },
              map: function (cb) { return mkList(cb ? els.map(function (e, i) { return cb(e, i); }) : []); },
              filter: function (cb) { return mkEls(cb ? els.filter(function (e, i) { return cb(e, i); }) : []); },
              select: function (sel) {
                if (!sel || els.length === 0) return mkEls([]);
                var out = [];
                els.forEach(function (e) {
                  var sub = splitIds(__domSelect(e._id, String(sel)));
                  for (var i = 0; i < sub.length; i++) out.push(sub[i]);
                });
                return mkEls(out);
              },
              addClass: function (c) { els.forEach(function (e) { e.addClass(c); }); return this; },
              removeClass: function (c) { els.forEach(function (e) { e.removeClass(c); }); return this; },
              remove: function () { els.forEach(function (e) { e.remove(); }); return this; }
            };
          }
          function mkHttp() {
            var h = {
              _method: 'GET', url: null, _reqHeaders: {}, _body: null, _contentType: null, _syncCookie: true, _res: null,
              request: function (u) { h.url = u; h._res = null; return h; },
              get: function (u) { return h.request(u).method('GET'); },
              post: function (u) { return h.request(u).method('POST'); },
              put: function (u) { return h.request(u).method('PUT'); },
              'delete': function (u) { return h.request(u).method('DELETE'); },
              patch: function (u) { return h.request(u).method('PATCH'); },
              head: function (u) { return h.request(u).method('HEAD'); },
              method: function (m) { h._method = (m || 'GET').toUpperCase(); h._res = null; return h; },
              header: function (k, v) { h._reqHeaders[k] = v == null ? '' : String(v); return h; },
              headers: function (hs) {
                if (hs === undefined) return h.responseHeaders();
                if (hs) { for (var k in hs) h._reqHeaders[k] = hs[k] == null ? '' : String(hs[k]); }
                return h;
              },
              body: function (b) {
                h._body = (b == null) ? '' : String(b);
                var explicitCt = null;
                for (var k in h._reqHeaders) {
                  if (k.toLowerCase() === 'content-type') { explicitCt = h._reqHeaders[k]; break; }
                }
                h._contentType = explicitCt || 'application/json; charset=utf-8';
                h._res = null;
                return h;
              },
              params: function (ps) {
                if (ps) {
                  var parts = [];
                  for (var k in ps) parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(ps[k] == null ? '' : String(ps[k])));
                  h._body = parts.join('&'); h._contentType = 'application/x-www-form-urlencoded';
                  h._res = null;
                }
                return h;
              },
              param: function (k, v) { var o = {}; o[k] = v; return h.params(o); },
              form: function (d) { return h.params(d); },
              data: function (d) { return h.params(d); },
              queries: function (qs) {
                if (qs && h.url) {
                  var parts = [];
                  for (var k in qs) parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(qs[k] == null ? '' : String(qs[k])));
                  if (parts.length) h.url = h.url + (h.url.indexOf('?') >= 0 ? '&' : '?') + parts.join('&');
                  h._res = null;
                }
                return h;
              },
              timeout: function (ms) { return h; },
              syncCookie: function (s) { h._syncCookie = !!s; return h; },
              _exec: function () {
                if (!h._res) {
                  h._res = __httpExecute(h._method, h.url || '', JSON.stringify(h._reqHeaders), h._body, h._contentType);
                }
                return h._res;
              },
              string: function () { return h._exec().body || ''; },
              text: function () { return h.string(); },
              bytes: function () { return h._exec().body || ''; },
              base64: function () { return h._exec().base64 || ''; },
              json: function () { return Json.parse(h.string()); },
              html: function () { return Html.parse(h.string(), h.url || ''); },
              document: function () { return h.html(); },
              statusCode: function () { return h._exec().code; },
              get ok() { var c = h._exec().code; return c >= 200 && c <= 399; },
              get status() { return h._exec().code; },
              statusMessage: function () { return h._exec().message || ''; },
              responseHeaders: function () { return h._exec().headers; },
              contentType: function () {
                var hs = h._exec().headers || {};
                return hs['Content-Type'] || hs['content-type'] || '';
              }
            };
            return h;
          }
          ${baseUrlPrelude()}
          ${configPrelude()}
          globalThis.Html = {
            parse: function (html, baseUri) {
              var raw = html == null ? '' : String(html);
              var id = __domParse(raw, baseUri == null ? '' : String(baseUri));
              return mkEl(id);
            },
            select: function (html, sel) {
              return Html.parse(html).select(sel);
            },
            clean: function (html, tags) {
              var raw = html == null ? '' : String(html);
              var list = Array.isArray(tags) ? tags : (tags ? [String(tags)] : []);
              return __htmlClean(raw, JSON.stringify(list));
            },
            urlEncode: function (s) { return encodeURIComponent(s == null ? '' : String(s)); },
            urlDecode: function (s) { try { return decodeURIComponent(s == null ? '' : String(s)); } catch (e) { return String(s || ''); } }
          };
          globalThis.Json = {
            parse: function (s) {
              if (s === null || s === undefined || s.length === 0) return null;
              var t = String(s).trim();
              if (t.length === 0) return null;
              return JSON.parse(t);
            },
            stringify: function (v) { return JSON.stringify(v); }
          };
          globalThis.Response = {
            success: function (data, data2) {
              return data2 === undefined ? { code: 0, data: data } : { code: 0, data: data, data2: data2 };
            },
            error: function (a, b, c) {
              if (typeof a === 'number' && c !== undefined) return { code: a, data2: b, message: c };
              if (typeof a === 'number') return { code: a, data2: b };
              return { code: 1, data2: a };
            }
          };
          globalThis.Http = mkHttp();
          globalThis.fetch = function (url, opts) {
            var h = mkHttp();
            h.request(url == null ? (globalThis.BASE_URL || '') : String(url));
            if (opts && typeof opts === 'object') {
              if (opts.queries) h.queries(opts.queries);
              if (opts.method) h.method(opts.method);
              if (opts.headers) h.headers(opts.headers);
              if (opts.body !== undefined && opts.body !== null) {
                if (typeof opts.body === 'object') h.form(opts.body);
                else h.body(opts.body);
              }
            }
            return h;
          };
          globalThis.UserAgent = {
            android: function () { return 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36'; },
            iOS: function () { return 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_1_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1'; },
            desktop: function () { return 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36'; },
            mobile: function () { return 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36'; },
            chrome: function () { return 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36'; },
            system: function () { return 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_1_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1'; }
          };
          globalThis.Engine = {
            newBrowser: function () {
              if (!__browserHasLoader()) {
                throw new Error('Browser API chỉ có trên desktop (Playwright Chromium) — iOS/macOS không hỗ trợ');
              }
              var lastHtml = '';
              var lastErr = null;
              var closed = false;
              var pendingCookie = null;
              var defaultReadyJs = "(function(){ var bodyText = (document.body && document.body.innerText) || ''; var hasCaptcha = !!(document.querySelector('iframe[src*=\"turnstile\"], iframe[src*=\"recaptcha\"], .g-recaptcha, .h-captcha, #captcha') || (bodyText.indexOf('Xác thực') !== -1 && (bodyText.indexOf('Captcha') !== -1 || bodyText.indexOf('mã xác nhận') !== -1 || bodyText.indexOf('Mã xác thực') !== -1))); if (hasCaptcha) return ''; var m = window.location.pathname.match(/\\/truyen\\/[^\\/]+\\/\\d+\\/([^\\/]+)\\/([^\\/]+)/); var el = m ? (document.getElementById('cld-' + m[1] + '-' + m[2]) || document.querySelector(\"[id^='cld-'][id$='-\" + m[2] + \"']\")) : document.querySelector(\"[id^='cld-']\"); if (el && (el.innerText||'').trim().length > 80) return '1'; var mc = document.getElementById('maincontent'); if (mc) { var t = (mc.innerText||'').trim(); if (t.length > 100 && t.indexOf('Nhấp vào để tải') === -1 && t.indexOf('Đang tải nội dung') === -1 && t.indexOf('Vui lòng xác nhận') === -1) return '1'; } return ''; })()";
              function loadUrl(u, timeoutMs) {
                lastErr = null;
                closed = false;
                var h = __browserLoad(u == null ? '' : String(u), defaultReadyJs, Number(timeoutMs) || 90000, pendingCookie);
                if (!h) {
                  lastErr = 'Không tải được trang qua trình duyệt WebView iOS (người dùng đã đóng hoặc hết thời gian).';
                  closed = true;
                  return null;
                }
                lastHtml = String(h);
                return Html.parse(lastHtml);
              }
              return {
                setCookies: function (u, c) { pendingCookie = c ? String(c) : null; return this; },
                launch: function (u, timeout) { return loadUrl(u, timeout || 90000); },
                launchVisible: function (u, timeout) { return loadUrl(u, timeout || 120000); },
                html: function () { return lastHtml ? Html.parse(lastHtml) : null; },
                callJs: function () { return null; },
                lastError: function () { return lastErr; },
                isClosed: function () { return closed; },
                close: function () { closed = true; }
              };
            }
          };
          var consoleObj = { log: function (m) { __consoleLog(m === undefined ? 'undefined' : (typeof m === 'object' ? JSON.stringify(m) : String(m))); } };
          globalThis.Console = consoleObj;
          globalThis.console = consoleObj;
          globalThis.localStorage = {
            getItem: function (k) { return __lsGet(k == null ? null : String(k)); },
            setItem: function (k, v) { __lsSet(k == null ? null : String(k), v == null ? null : String(v)); },
            removeItem: function (k) { __lsRemove(k == null ? null : String(k)); }
          };
          var pluginCfg = ${configJsonLiteral()};
          globalThis.localConfig = {
            getItem: function (k) { return (k && pluginCfg[k] !== undefined) ? pluginCfg[k] : null; },
            setItem: function () {}
          };
          var baseUrlOverride = "${baseUrlOverrideValue().jsEscaped()}";
          globalThis.load = function (name) {
            var clean = name == null ? '' : String(name);
            var src = __loadJsFile(clean);
            if (src === null || src === undefined) return null;
            // Eval trực tiếp trong global scope (load() của Rhino eval + trả giá trị cuối)
            var out = (0, eval)(src);
            if (baseUrlOverride && (clean === 'config.js' || clean === './config.js' || clean === 'src/config.js')) {
              globalThis.BASE_URL = baseUrlOverride;
            }
            return out;
          };
          globalThis.sleep = function (ms) { __sleepMs(Number(ms) || 0); };
        })();
        """.trimIndent()

    private fun baseUrlOverrideValue(): String =
        pluginConfig?.get("BASE_URL")?.trim()?.removeSuffix("/").orEmpty()

    /** BASE_URL inject — plugin có config.js thì bỏ (load('config.js') tự override sau nếu user có BASE_URL). */
    private fun baseUrlPrelude(): String {
        val hasConfigScript = extraScripts?.containsKey("config.js") == true
        if (hasConfigScript) return ""
        val effective = baseUrlOverrideValue().ifEmpty { baseUrl.orEmpty() }
        if (effective.isEmpty()) return ""
        return """globalThis.BASE_URL = "${effective.jsEscaped()}";"""
    }

    /** Plugin config keys làm JS constants (vBook extension-api). */
    private fun configPrelude(): String {
        val cfg = pluginConfig ?: return ""
        val hasConfigScript = extraScripts?.containsKey("config.js") == true
        val sb = StringBuilder()
        for ((k, v) in cfg) {
            if (k == "BASE_URL" && (v.isBlank() || hasConfigScript)) continue
            if (k.isNotEmpty() && k.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
                sb.append("globalThis.").append(k).append(" = \"").append(v.jsEscaped()).append("\";\n")
            }
        }
        return sb.toString()
    }

    private fun configJsonLiteral(): String = (pluginConfig ?: emptyMap())
        .entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            "\"${k.jsEscaped()}\":\"${v.jsEscaped()}\""
        }

    private fun String.jsEscaped(): String = replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")

    private companion object {
        private const val TIMEOUT_MILLIS = 30_000L
        private const val MEMORY_LIMIT_BYTES = 50L * 1024 * 1024
    }
}

/** Apple actual factory — QuickJS sandbox. */
actual fun createSandbox(
    log: EngineLogger,
    config: SandboxConfig.() -> Unit,
): JsSandbox {
    val cfg = SandboxConfig().apply(config)
    return JsSandbox(log, cfg)
}
