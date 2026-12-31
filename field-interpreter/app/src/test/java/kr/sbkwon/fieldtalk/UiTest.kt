package kr.sbkwon.fieldtalk

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kr.sbkwon.fieldtalk.audio.*
import kr.sbkwon.fieldtalk.core.*
import kr.sbkwon.fieldtalk.data.*
import kr.sbkwon.fieldtalk.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Robolectric에는 Android Keystore가 없어 평문 저장소로 바꿔 끼운다. 실제 암호화는 기기에서만 확인할 수 있다. */
class TestApp : App() {
    override val secrets by lazy { SecretStore(this, getSharedPreferences("t", 0)) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi", application = TestApp::class)
class UiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<App>()

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(Canvas(b)) }
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val turns = listOf(
        Turn(1, 1767150000000, Lang.KO, Lang.VI, "미드솔 경도를 다시 확인해 주세요", "미드솔 경도를 다시 확인해 주세요", "Vui lòng kiểm tra lại độ cứng đế giữa.", listOf("미드솔 → đế giữa", "경도 → độ cứng"), Latency(320, 280, 190, 830), true, engines = "deepgram / gemini / cartesia"),
        Turn(2, 1767150060000, Lang.KO, Lang.VI, "페바 샘플은 내일 보내겠습니다", "PEBA 샘플은 내일 보내겠습니다", "Mẫu PEBA sẽ được gửi vào ngày mai.", listOf("PEBA"), Latency(410, 620, 540, 1720), true, engines = "deepgram / gemini / cartesia"),
    )

    @Test fun live() {
        val st = LiveState(Phase.LISTENING, Route(Endpoint.PHONE, Endpoint.GLASSES), "금형 수정은 언제까지", turns, true)
        rule.setContent { FieldTheme { Box(Modifier.fillMaxSize().background(C.bg)) { LiveScreen(st, Settings(), "Mijia Smart Audio Glasses 2", emptyList(), {}, {}, {}, {}, {}, {}) } } }
        rule.onNodeWithText("Mẫu PEBA sẽ được gửi vào ngày mai.").assertIsDisplayed()
        rule.onNodeWithText("음성 중단").assertIsEnabled()
        shot("1_live")
    }

    @Test fun wholeAppTabsAndGlossaryEdit() {
        rule.setContent { AppUi(app) {} }
        rule.onNodeWithText("먼저", substring = true).assertExists(); shot("0_first_run")
        rule.onNodeWithText("엔진").performClick(); rule.onNodeWithText("엔진 선택").assertIsDisplayed(); shot("2_engines")
        rule.onNodeWithText("용어집").performClick()
        rule.onNodeWithText("문장을 입력하세요").performTextInput("미드솔 경도를 확인해 주세요")
        rule.onNodeWithText("매칭된 용어", substring = true).assertIsDisplayed(); shot("3_glossary")
        rule.onNodeWithText("용어 추가").performClick()
        rule.onNodeWithText("대표 표기 (canonical)").performTextInput("test term"); shot("3b_editor")
        rule.onNodeWithText("저장").performClick()
        rule.runOnIdle { assertEquals("test_term", app.glossary.state.value.presets["footwear_material"]!!.terms.first().id) }
        assertTrue(File(app.filesDir, "glossary.json").readText().contains("test_term"))
        rule.onNodeWithText("기록").performClick(); rule.onNodeWithText("응답 속도").assertIsDisplayed()
    }

    @Test fun comboChart() {
        val rows = listOf(
            ComboResult("Deepgram + Google Gemini + Cartesia", 420, 510, 230, "미드솔 경도를 확인해 주세요", "Vui lòng kiểm tra độ cứng đế giữa."),
            ComboResult("Azure Speech + OpenAI + Azure Speech", 640, 720, 390, "미드솔 경도를 확인해 주세요", "Hãy kiểm tra độ cứng đế giữa."),
            ComboResult("Soniox + Anthropic Claude + Cartesia", error = "Soniox API 키가 없습니다"),
        )
        rule.setContent { FieldTheme { Box(Modifier.fillMaxSize().background(C.bg).padding(12.dp)) { Card { ComboChart(rows) } } } }
        rule.onNodeWithText("1160 ms").assertIsDisplayed(); rule.onNodeWithText("목표 초과", substring = true).assertIsDisplayed(); shot("2c_combo")
    }

    @Test fun engineTabControls() {
        app.settings.update { it.copy(tts = "android", speed = 1f) }
        rule.setContent { AppUi(app, 1) {} }
        rule.onNodeWithContentDescription("말하기 속도").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(1.3f) }
        rule.onNodeWithText("1.3배").assertExists()
        assertEquals(1.3f, SettingsStore(app).state.value.speed)
        rule.onNodeWithText("미리듣기", substring = true).assertIsEnabled()
        rule.onNodeWithText("문장 녹음").performScrollTo(); rule.onNodeWithText("이 조합 측정").assertIsNotEnabled(); shot("2d_controls")
    }

    @Test fun history() {
        rule.setContent { FieldTheme { Box(Modifier.fillMaxSize().background(C.bg)) { HistoryScreen(turns) {} } } }
        rule.onNodeWithText("50%").assertIsDisplayed(); shot("4_history")
    }

    @Test fun benchmarkChart() {
        val rows = listOf(
            BenchResult(Stage.STT, "a", "Deepgram", "nova-3", 95, 310), BenchResult(Stage.STT, "b", "Soniox", "stt-rt-v6", noKey = true),
            BenchResult(Stage.LLM, "c", "Google Gemini", "gemini-3.5-flash-lite", 120, 410), BenchResult(Stage.LLM, "d", "Anthropic Claude", "claude-haiku-5-5", 160, 620),
            BenchResult(Stage.LLM, "e", "OpenAI", "gpt-6-luna", error = "API 키가 거부되었습니다 (HTTP 401)"), BenchResult(Stage.TTS, "f", "Cartesia", "sonic-3.6", 110, 240), BenchResult(Stage.TTS, "g", "Android 기본 (오프라인)", "기기 설정", running = true),
        )
        rule.setContent { FieldTheme { Box(Modifier.fillMaxSize().background(C.bg).padding(12.dp)) { Card { BenchChart(rows) } } } }
        rule.onNodeWithText("620 ms").assertIsDisplayed(); shot("2b_bench")
    }
}
