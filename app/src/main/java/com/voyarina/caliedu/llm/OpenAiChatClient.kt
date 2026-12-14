package com.voyarina.caliedu.llm

import com.voyarina.caliedu.data.LlmSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

open class ChatException(message: String) : IOException(message)

/** 带状态码的失败。429 / 5xx 是「等一下就好了」，值得退避后重试。 */
class ChatHttpException(val code: Int, val retryAfter: Long?, message: String) : ChatException(message) {
    val retryable: Boolean get() = code == 429 || code in 500..599
}

/** SSE 的一行 → 增量。抽成纯函数，好在单测里钉住行为。 */
internal object Sse {

    fun delta(line: String, json: Json): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val data = trimmed.removePrefix("data:").trim()
        if (data.isEmpty() || data == "[DONE]") return null
        return runCatching {
            json.parseToJsonElement(data).jsonObject["choices"]
                ?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("delta")?.jsonObject
                ?.get("content")?.jsonPrimitive?.content
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun isDone(line: String): Boolean = line.trim() == "data: [DONE]" || line.trim() == "data:[DONE]"
}

interface ChatChannel {
    /** [label] 只给人看：直连时用作进度文案，接力时告诉用户这一包是干什么的。 */
    suspend fun complete(system: String, user: String, json: Boolean, label: String = ""): String

    /**
     * 流式版本。[onDelta] 会在每个增量到达时被调用，返回值是全文。
     * 默认退化成一次性返回——不是所有通道都值得实现流式。
     */
    suspend fun stream(system: String, user: String, onDelta: (String) -> Unit): String {
        val text = complete(system, user, json = false)
        onDelta(text)
        return text
    }
}

/**
 * 只实现一种协议：OpenAI 兼容的 /chat/completions。
 * DeepSeek、Kimi、智谱、LM Studio、llama-server、Ollama 都吃这一套。
 */
class OpenAiChatClient(private val settings: LlmSettings) : ChatChannel {

    companion object {
        // 全进程共享：连接池和 TLS 会话只有复用才省得到。
        // 每次请求 new 一个的话，teachAll 一课六批就是六个连接池。
        private val CLIENT = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(600, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    private val client = CLIENT

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun endpoint(): String {
        val base = settings.baseUrl.trim().trimEnd('/')
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    /** usage: {prompt_tokens, completion_tokens}。各家兼容实现大多带；没有就当 0，次数照记。 */
    private fun JsonObject.usageOrNull(): Pair<Long, Long>? {
        val usage = this["usage"]?.jsonObject ?: return null
        val prompt = usage["prompt_tokens"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        val completion = usage["completion_tokens"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        return prompt to completion
    }

    /**
     * Key 是明文放进 Authorization 头的。
     *
     * 发到公网还走 http://，等于把 Key 明文交给路上任何一个节点；本机或局域网
     * 自建模型（LM Studio、Ollama）通常只有 http，那些必须放行。
     * 所以这里只挡「公网 + 明文」，不动本地。
     */
    private fun guardPlainText() {
        val url = runCatching { java.net.URL(endpoint()) }.getOrNull() ?: return
        if (url.protocol != "http") return
        if (isLocalHost(url.host)) return
        throw ChatException(
            "${url.host} 是公网地址，用 http 会把 Key 明文发出去。改成 https:// 再试。"
        )
    }

    private fun isLocalHost(host: String): Boolean {
        val h = host.lowercase().trim('[', ']')
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "10.0.2.2") return true
        val parts = h.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        val (a, b) = parts
        return a == 10 ||
            a == 127 ||
            (a == 192 && b == 168) ||
            (a == 172 && b in 16..31)
    }

    override suspend fun complete(system: String, user: String, json: Boolean, label: String): String {
        return try {
            send(system, user, jsonMode = json)
        } catch (e: ChatException) {
            if (json && e.message?.contains("response_format") == true) send(system, user, jsonMode = false) else throw e
        }
    }

    private fun payload(system: String, user: String, jsonMode: Boolean, streamMode: Boolean = false): String =
        buildJsonObject {
            put("model", settings.model)
            put("temperature", 0.3)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", system)
                }
                addJsonObject {
                    put("role", "user")
                    put("content", user)
                }
            }
            if (jsonMode) putJsonObject("response_format") { put("type", "json_object") }
            if (streamMode) put("stream", true)
        }.toString()

    /**
     * SSE：每行 `data: {...}`，取 `choices[0].delta.content`。
     * 用同步 execute 而不是 enqueue，因为要边读边吐；协程取消时关掉连接即可。
     */
    override suspend fun stream(system: String, user: String, onDelta: (String) -> Unit): String {
        guardPlainText()
        val request = Request.Builder()
            .url(endpoint())
            .addHeader("Authorization", "Bearer ${settings.apiKey}")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(payload(system, user, jsonMode = false, streamMode = true).toRequestBody("application/json".toMediaType()))
            .build()
        return withContext(Dispatchers.IO) {
            val call = client.newCall(request)
            // 协程取消时打断阻塞读；正常读完也会触发一次，对已消费完的连接无害。
            // 没有这句的话，关掉追问面板后 socket 要挂到服务端再吐一行或 600 秒超时。
            currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { call.cancel() } }
            val response = try {
                call.execute()
            } catch (e: IOException) {
                throw translate(e)
            }
            try {
                if (!response.isSuccessful) {
                    throw ChatException(httpMessage(response.code, runCatching { response.body?.string() }.getOrNull().orEmpty()))
                }
                UsageMeter.add(0, 0)
                val source = response.body?.source() ?: throw ChatException("服务器没有返回内容。")
                val out = StringBuilder()
                while (currentCoroutineContext().isActive) {
                    val line = source.readUtf8Line() ?: break
                    if (Sse.isDone(line)) break
                    val delta = Sse.delta(line, json) ?: continue
                    out.append(delta)
                    onDelta(delta)
                }
                if (out.isEmpty()) throw ChatException("模型没有吐出任何内容，换个模型试试。")
                out.toString()
            } finally {
                runCatching { response.close() }
            }
        }
    }

    private suspend fun send(system: String, user: String, jsonMode: Boolean): String {
        guardPlainText()
        val request = Request.Builder()
            .url(endpoint())
            .addHeader("Authorization", "Bearer ${settings.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(payload(system, user, jsonMode).toRequestBody("application/json".toMediaType()))
            .build()
        val body = callWithRetry(request)
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw ChatException("接口返回的不是 JSON：${body.take(120)}")
        root.usageOrNull()?.let { UsageMeter.add(it.first, it.second) }
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
        val content = choice?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.content
        val reasoning = choice?.get("message")?.jsonObject?.get("reasoning_content")?.jsonPrimitive?.content
        val text = content?.takeIf { it.isNotBlank() } ?: reasoning
        return text?.takeIf { it.isNotBlank() }
            ?: throw ChatException("模型返回了空内容。思考型模型有时把结果放在 reasoning_content，可换个非思考模型再试。")
    }

    /**
     * 429 / 5xx 最多重试两次：间隔先看 Retry-After（秒），没有就 1s、2s 退避。
     * 只重试「等一下就好了」的失败；连接层错误不重试——超时重发容易把十分钟的等待翻倍。
     */
    private suspend fun callWithRetry(request: Request): String {
        var attempt = 0
        while (true) {
            try {
                return call(request)
            } catch (e: ChatHttpException) {
                attempt++
                if (!e.retryable || attempt >= 3) throw e
                delay(e.retryAfter ?: 1_000L * attempt)
            }
        }
    }

    private suspend fun call(request: Request): String = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isActive) return
                cont.resumeWithException(translate(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val text = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                if (!cont.isActive) return
                if (!response.isSuccessful) {
                    cont.resumeWithException(
                        ChatHttpException(
                            response.code,
                            response.header("Retry-After")?.toLongOrNull(),
                            httpMessage(response.code, text),
                        )
                    )
                    return
                }
                cont.resume(text)
            }
        })
    }

    private fun translate(e: IOException): ChatException = when (e) {
        is UnknownHostException -> ChatException("连不上服务器，检查网络或地址：${settings.baseUrl}")
        is SocketTimeoutException -> ChatException("等太久没回应。本地模型读完整个提示词可能要几分钟，也可以先取消。")
        else -> ChatException("请求失败：${e.message ?: e::class.simpleName}")
    }

    private fun httpMessage(code: Int, body: String): String {
        val detail = body.take(200)
        return when (code) {
            401, 403 -> "Key 被拒绝（$code）。检查 Key 是否填错或已过期。$detail"
            404 -> "地址或模型名不对（404）。当前地址 ${endpoint()}，模型 ${settings.model}。$detail"
            429 -> "请求太频繁或额度用完（429）。$detail"
            in 500..599 -> "服务端出错（$code），稍后再试。$detail"
            else -> "HTTP $code：$detail"
        }
    }
}
