package kr.sbkwon.fieldtalk

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kr.sbkwon.fieldtalk.ui.AppUi

class MainActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (granted(Manifest.permission.RECORD_AUDIO)) InterpreterService.start(this)
        else android.widget.Toast.makeText(this, "마이크 권한이 있어야 통역할 수 있습니다", android.widget.Toast.LENGTH_LONG).show()
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun start() {
        val need = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filterNot(::granted)
        // 알림이나 블루투스를 거절해도 폰 마이크로는 쓸 수 있으므로 마이크만 필수.
        if (need.isEmpty()) InterpreterService.start(this) else ask.launch(need.toTypedArray())
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent { AppUi(application as App, onStart = ::start) }
    }
}
