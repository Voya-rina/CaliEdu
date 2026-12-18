package com.voyarina.caliedu

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {

    /** 从别的应用分享/划词带进来的文本，交给 Compose 侧灌进输入框。 */
    private var incoming by mutableStateOf<String?>(null)

    /** 从微信 / QQ 等「用 CaliEdu 打开」或分享过来的文件 uri，交给资料库导入。 */
    private var incomingFile by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // auto 会按系统深浅色挑状态栏图标；固定 light 的话深色下会先出现一组黑图标。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // 旋转屏幕时 intent 还是那条 ACTION_SEND。不加这个判断的话，
        // 用户改过的输入会被原始分享文本重新盖掉一遍。
        if (savedInstanceState == null) route(intent)
        setContent {
            CaliEduApp(
                sharedText = incoming,
                onSharedConsumed = { incoming = null },
                sharedFile = incomingFile,
                onFileConsumed = { incomingFile = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route(intent)
    }

    private fun route(intent: Intent?) {
        val file = extractFile(intent)
        if (file != null) {
            incoming = null
            incomingFile = file
            return
        }
        extract(intent)?.let {
            incomingFile = null
            incoming = it
        }
    }

    /**
     * 文件入口：系统「用其他应用打开」的 content/file uri，或分享里的 EXTRA_STREAM。
     * 真正写盘和按扩展名分发由 ViewModel 做。
     */
    private fun extractFile(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme == "content" || it.scheme == "file" }

            Intent.ACTION_SEND -> {
                if (!intent.hasExtra(Intent.EXTRA_STREAM)) return null
                if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }

            else -> null
        }
    }

    /**
     * 三条入口：别的 App 分享文本、系统划词菜单、外部用 view 打开一段文本。
     */
    private fun extract(intent: Intent?): String? {
        if (intent == null) return null
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        return text?.takeIf { it.isNotBlank() }?.take(MAX_SHARED)
    }

    private companion object {
        /** 分享进来的文本最多收这么多；再长的题面注定要被截，先在这里止损。 */
        const val MAX_SHARED = 20_000
    }
}
