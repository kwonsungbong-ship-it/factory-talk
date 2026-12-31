package kr.sbkwon.fieldtalk.stt

import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.apiError
import kr.sbkwon.fieldtalk.core.http
import kr.sbkwon.fieldtalk.core.userMessage
import kr.sbkwon.fieldtalk.data.Secret
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

data class SttConfig(
    val key: String,
    val model: String,
    val lang: Lang,
    /** 인식 강화 단어 (용어집의 stt_boost). */
    val boost: List<String> = emptyList(),
    /** Azure에서만 쓴다. */
    val region: String = "",
)

sealed interface SttEvent {
    data object Ready : SttEvent
    /** 지금 말하는 문장 전체의 임시 자막. */
    data class Interim(val text: String) : SttEvent
    /** 확정된 한 문장. */
    data class Final(val text: String) : SttEvent
    /** [fatal]이면 다시 연결해도 소용없다 (키 오류 등). */
    data class Closed(val reason: String, val fatal: Boolean) : SttEvent
}

interface SttSession {
    /** 16비트 모노 PCM. 엔진의 [SttEngine.sampleRate]에 맞춰야 한다. */
    fun send(pcm: ByteArray)
    fun close()
}

/** 새 STT를 추가하려면 이 인터페이스를 구현하고 Registry에 등록한다. */
interface SttEngine {
    val id: String
    val label: String
    val secret: Secret
    val defaultModel: String
    val sampleRate: Int
    fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession
    /** 비용이 거의 없는 인증 확인 요청. */
    fun probe(key: String, region: String): Request
}

/** WebSocket 방식 STT의 공통 부분. 연결이 끝나면 Closed를 정확히 한 번 알린다. */
abstract class WsSession(req: Request, private val on: (SttEvent) -> Unit) : SttSession {
    @Volatile private var closed = false
    @Volatile protected var open = false

    protected abstract fun onOpened(ws: WebSocket)
    protected abstract fun onText(ws: WebSocket, text: String)
    protected open fun goodbye(ws: WebSocket) {}
    abstract override fun send(pcm: ByteArray)

    protected fun emit(e: SttEvent) { if (!closed) on(e) }

    protected fun fail(reason: String, fatal: Boolean) {
        if (closed) return
        closed = true
        ws.cancel()
        on(SttEvent.Closed(reason, fatal))
    }

    protected val ws: WebSocket = http.newWebSocket(req, object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { onOpened(webSocket); open = true }
        override fun onMessage(webSocket: WebSocket, text: String) { if (!closed) onText(webSocket, text) }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            fail("연결이 종료되었습니다 ($code ${reason.take(120)})".trim(), code == 1008)
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (response != null && response.code != 101) fail(apiError(response).message!!, response.code in 400..499 && response.code != 408 && response.code != 429)
            else fail(t.userMessage(), false)
        }
    })

    override fun close() {
        if (closed) return
        closed = true
        runCatching { goodbye(ws) }
        ws.close(1000, null)
    }
}
