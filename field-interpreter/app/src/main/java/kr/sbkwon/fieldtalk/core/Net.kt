package kr.sbkwon.fieldtalk.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message)

/** 연결 하나를 재사용해야 문장마다 TLS 협상 시간을 쓰지 않으므로 클라이언트는 앱 전체에서 하나만 쓴다. */
val http: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()
}

val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }
private val JSON_TYPE = "application/json".toMediaType()

fun JsonElement.toBody() = toString().toRequestBody(JSON_TYPE)
fun parseObj(s: String): JsonObject? = runCatching { lenientJson.parseToJsonElement(s) as? JsonObject }.getOrNull()
fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
fun JsonObject.bool(k: String): Boolean = str(k) == "true"
fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray).orEmpty()

/** 요청을 실행한다. 코루틴이 취소되면 막혀 있는 소켓도 바로 끊는다 (Barge-in 때 과금과 대기 방지). */
private suspend fun <R> call(req: Request, use: suspend (Response) -> R): R = coroutineScope {
    val call = http.newCall(req)
    var finished = false
    val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
        try { awaitCancellation() } finally { if (!finished) call.cancel() }
    }
    try {
        call.execute().use { r ->
            if (!r.isSuccessful) throw apiError(r)
            use(r)
        }
    } catch (e: IOException) {
        currentCoroutineContext().ensureActive() // 취소 때문에 난 오류는 취소로 바꾼다
        throw e
    } finally {
        finished = true
        watcher.cancel()
    }
}

private fun <T> stream(req: Request, read: suspend (Response, suspend (T) -> Unit) -> Unit): Flow<T> =
    flow { call(req) { r -> read(r) { emit(it) } } }.flowOn(Dispatchers.IO)

fun sse(req: Request): Flow<JsonObject> = stream(req) { r, emit ->
    val src: BufferedSource = r.body!!.source()
    while (true) {
        val line = src.readUtf8Line() ?: break
        if (!line.startsWith("data:")) continue
        val data = line.substring(5).trim()
        if (data == "[DONE]") break
        parseObj(data)?.let { emit(it) }
    }
}

/** 16비트 PCM 스트림. 샘플 중간에서 잘리지 않게 항상 짝수 바이트로 내보낸다. */
fun pcm(req: Request): Flow<ByteArray> = stream(req) { r, emit ->
    val src = r.body!!.source()
    val buf = ByteArray(4096)
    var carry = -1
    while (true) {
        val off = if (carry >= 0) { buf[0] = carry.toByte(); 1 } else 0
        val n = src.read(buf, off, buf.size - off)
        if (n < 0) break
        val total = n + off
        carry = if (total % 2 == 1) buf[total - 1].toInt() and 0xFF else -1
        val even = total - total % 2
        if (even > 0) emit(buf.copyOf(even))
    }
}

suspend fun request(req: Request): String = withContext(Dispatchers.IO) { call(req) { it.body?.string().orEmpty() } }

fun apiError(r: Response): ApiException {
    val body = runCatching { r.peekBody(4096).string() }.getOrDefault("")
    val o = parseObj(body)
    val detail = o?.obj("error")?.str("message") ?: o?.str("message") ?: o?.str("err_msg") ?: o?.str("error") ?: ""
    return ApiException(r.code, explain(r.code, detail))
}

fun explain(code: Int, detail: String): String {
    val head = when (code) {
        401, 403 -> "API 키가 거부되었습니다"
        402 -> "잔액이 부족합니다"
        404 -> "모델이나 주소를 찾을 수 없습니다"
        429 -> "요청 한도를 넘었습니다"
        in 500..599 -> "서버 오류입니다"
        else -> "요청이 거부되었습니다"
    }
    return "$head (HTTP $code)" + if (detail.isBlank()) "" else ": ${detail.take(160)}"
}

fun Throwable.userMessage(): String = when (this) {
    is CancellationException -> "취소됨"
    is ApiException -> message.orEmpty()
    is java.net.UnknownHostException -> "인터넷에 연결되어 있지 않습니다"
    is java.net.SocketTimeoutException -> "응답 시간이 초과되었습니다"
    else -> message ?: javaClass.simpleName
}
