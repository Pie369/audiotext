package dev.haipham22.leechtext.util

import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.HttpResult
import dev.haipham22.leechtext.plugin.js.api.HttpSpec
import dev.haipham22.leechtext.plugin.js.api.httpExecute

/** Public HTTP GET helper cho :app-shared (UpdateCheck tải JSON / asset .msi từ GitHub). */
fun httpGetRaw(
    url: String,
    headers: Map<String, String> = emptyMap(),
    log: EngineLogger,
): HttpResult = httpExecute(HttpSpec(method = "GET", url = url, headers = headers), log)
